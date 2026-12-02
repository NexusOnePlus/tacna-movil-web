import { json } from '@sveltejs/kit';
import type { RequestHandler } from './$types';
import type { BusPosition, BusType, RouteDirection } from '#lib/types';

const MAX_BODY_BYTES = 1024;
const WEB_MERCATOR_LATITUDE = 85.05112878;
const CACHE_TTL_MS = 60_000;
const CACHE_MAX_ENTRIES = 200;

/** Fila de `buses` que identifica al conductor y su vehículo. */
type FleetRow = {
	id: string;
	route_id: string | null;
	plate: string;
	bus_type: BusType | null;
	direction: RouteDirection | null;
	routes: { short_code: string | null } | null;
};

type CacheEntry<T> = { value: T; expiresAt: number };

// El rastreador envía cada 5 s: 60 s de caché evitan dos viajes a Supabase por ping.
const userCache = new Map<string, CacheEntry<string>>();
const busCache = new Map<string, CacheEntry<FleetRow | null>>();

function coordinate(value: unknown, limit: number): number | null {
	if (typeof value === 'string') {
		const decimal = value.trim().replace(',', '.');
		if (!/^[+-]?\d+(?:\.\d+)?$/.test(decimal)) return null;
		value = Number(decimal);
	}
	if (typeof value !== 'number' || !Number.isFinite(value) || Math.abs(value) > limit) {
		return null;
	}
	return Math.round(value * 1e6) / 1e6;
}

export const POST: RequestHandler = async ({ request, url }) => {
	if (!import.meta.env.DEV && url.protocol !== 'https:') {
		return json({ error: 'Usa HTTPS.' }, { status: 400 });
	}
	const contentType = request.headers.get('content-type')?.split(';')[0].trim().toLowerCase();
	if (contentType !== 'application/json') {
		return json({ error: 'Se requiere application/json.' }, { status: 415 });
	}

	const reader = request.body?.getReader();
	if (!reader) return json({ error: 'Falta el reporte.' }, { status: 400 });
	const decoder = new TextDecoder('utf-8', { fatal: true });
	let report: Record<string, unknown>;
	try {
		let body = '';
		let size = 0;
		for (;;) {
			const { done, value } = await reader.read();
			if (done) break;
			size += value.byteLength;
			if (size > MAX_BODY_BYTES) {
				void reader.cancel().catch(() => {});
				return json({ error: 'El reporte supera 1 KiB.' }, { status: 413 });
			}
			body += decoder.decode(value, { stream: true });
		}
		report = JSON.parse(body + decoder.decode());
		if (!report || typeof report !== 'object' || Array.isArray(report)) throw new Error();
	} catch {
		return json({ error: 'Reporte JSON inválido.' }, { status: 400 });
	}

	// La identidad sale del token y el bus de `buses.driver_id`: el cliente
	// solo aporta coordenadas.
	const lat = coordinate(report.lat, WEB_MERCATOR_LATITUDE);
	const lng = coordinate(report.lng, 180);
	if (lat === null || lng === null) {
		return json({ error: 'Coordenadas inválidas.' }, { status: 422 });
	}

	const supabaseUrl = import.meta.env.VITE_SUPABASE_URL;
	const apiKey = import.meta.env.VITE_SUPABASE_ANON_KEY;
	if (!supabaseUrl || !apiKey) {
		return json({ error: 'Realtime sin configurar.' }, { status: 503 });
	}

	// Sin sesión no hay identidad: la placa por sí sola no prueba quién conduce.
	const authorization = request.headers.get('authorization') ?? '';
	const token = authorization.startsWith('Bearer ') ? authorization.slice(7).trim() : '';
	if (!token) {
		return json({ error: 'Inicia sesión como conductor.' }, { status: 401 });
	}

	const user = await verifyUser(supabaseUrl, apiKey, token);
	if (user.status === 'unauthorized') {
		return json({ error: 'La sesión no es válida o expiró.' }, { status: 401 });
	}
	if (user.status === 'error') {
		return json({ error: 'No se pudo validar la sesión.' }, { status: 502 });
	}

	const fleet = await lookupDriverBus(supabaseUrl, apiKey, user.userId);
	if (fleet.status === 'error') {
		return json({ error: 'No se pudo leer la flota.' }, { status: 502 });
	}
	if (!fleet.bus) {
		return json({ error: 'Tu usuario no tiene un bus asignado.' }, { status: 403 });
	}

	const bus = fleet.bus;
	const position: BusPosition = {
		bus_id: bus.id,
		route_id: bus.route_id ?? '',
		route_number: bus.routes?.short_code ?? '',
		plate: bus.plate,
		bus_type: bus.bus_type ?? null,
		direction: bus.direction ?? null,
		lat,
		lng,
		heading: 0,
		speed: 0,
		updated_at: new Date().toISOString()
	};

	const headers = authHeaders(apiKey);
	const response = await fetch(new URL('/realtime/v1/api/broadcast', supabaseUrl), {
		method: 'POST',
		headers,
		signal: AbortSignal.timeout(4_000),
		body: JSON.stringify({
			messages: [{ topic: 'buses-live', event: 'bus-location', private: false, payload: position }]
		})
	});
	if (response.ok) return new Response(null, { status: 204 });

	return json({ error: 'No se pudo difundir el reporte.' }, { status: 502 });
};

function authHeaders(apiKey: string): Record<string, string> {
	const headers: Record<string, string> = { apikey: apiKey, 'content-type': 'application/json' };
	if (apiKey.startsWith('eyJ')) headers.Authorization = `Bearer ${apiKey}`;
	return headers;
}

function readCache<T>(cache: Map<string, CacheEntry<T>>, key: string): T | undefined {
	const entry = cache.get(key);
	if (!entry) return undefined;
	if (entry.expiresAt <= Date.now()) {
		cache.delete(key);
		return undefined;
	}
	return entry.value;
}

function writeCache<T>(cache: Map<string, CacheEntry<T>>, key: string, value: T): void {
	if (cache.size >= CACHE_MAX_ENTRIES) cache.clear();
	cache.set(key, { value, expiresAt: Date.now() + CACHE_TTL_MS });
}

type UserResult =
	{ status: 'ok'; userId: string } | { status: 'unauthorized' } | { status: 'error' };

/** Valida el JWT contra Supabase Auth. 60 s de caché por token. */
async function verifyUser(supabaseUrl: string, apiKey: string, token: string): Promise<UserResult> {
	const key = `token:${token}`;
	const cached = readCache(userCache, key);
	if (cached !== undefined) return { status: 'ok', userId: cached };

	try {
		const response = await fetch(new URL('/auth/v1/user', supabaseUrl), {
			headers: { apikey: apiKey, Authorization: `Bearer ${token}` },
			signal: AbortSignal.timeout(3_000)
		});
		if (response.status === 401 || response.status === 403) return { status: 'unauthorized' };
		if (!response.ok) return { status: 'error' };

		const user = (await response.json()) as { id?: unknown };
		if (typeof user.id !== 'string' || !user.id) return { status: 'unauthorized' };

		writeCache(userCache, key, user.id);
		return { status: 'ok', userId: user.id };
	} catch {
		return { status: 'error' };
	}
}

type BusResult = { status: 'ok'; bus: FleetRow | null } | { status: 'error' };

/** Resuelve el bus por `driver_id`. 60 s de caché por conductor. */
async function lookupDriverBus(
	supabaseUrl: string,
	apiKey: string,
	userId: string
): Promise<BusResult> {
	const key = `driver:${userId}`;
	const cached = readCache(busCache, key);
	if (cached !== undefined) return { status: 'ok', bus: cached };

	try {
		const url = new URL('/rest/v1/buses', supabaseUrl);
		url.searchParams.set('select', 'id,route_id,plate,bus_type,direction,routes(short_code)');
		url.searchParams.set('driver_id', `eq.${userId}`);
		url.searchParams.set('limit', '1');

		const response = await fetch(url, {
			headers: authHeaders(apiKey),
			signal: AbortSignal.timeout(3_000)
		});
		if (!response.ok) return { status: 'error' };

		const rows = (await response.json()) as FleetRow[];
		const bus = rows[0] ?? null;
		writeCache(busCache, key, bus);
		return { status: 'ok', bus };
	} catch {
		return { status: 'error' };
	}
}
