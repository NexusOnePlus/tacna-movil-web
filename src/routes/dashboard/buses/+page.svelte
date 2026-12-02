<script lang="ts">
	import { onMount } from 'svelte';
	import ChevronDown from '@lucide/svelte/icons/chevron-down';
	import { friendlyError } from '#lib/format';
	import { supabase } from '#lib/supabase';
	import { session } from '#lib/stores/session.svelte';
	import {
		BUS_STATUS_LABEL,
		BUS_TYPE_LABEL,
		BUS_TYPE_VALUES,
		DIRECTION_LABEL,
		type Bus,
		type BusRoute,
		type BusStatus,
		type BusType,
		type RouteDirection
	} from '#lib/types';

	type BusRow = Bus & {
		routes: Pick<BusRoute, 'id' | 'name' | 'short_code' | 'color'> | null;
	};

	type Driver = { id: string; full_name: string };

	const STATUSES: BusStatus[] = ['active', 'inactive', 'maintenance'];

	let buses = $state<BusRow[]>([]);
	let routes = $state<BusRoute[]>([]);
	let drivers = $state<Driver[]>([]);
	let loading = $state(true);
	let saving = $state(false);
	let error = $state<string | null>(null);
	let notice = $state<string | null>(null);
	let showForm = $state(false);

	let form = $state({
		plate: '',
		route_id: '',
		capacity: 40,
		status: 'inactive' as BusStatus,
		bus_type: '' as BusType | '',
		direction: 'ida' as RouteDirection,
		driver_id: ''
	});

	onMount(async () => {
		await Promise.all([loadBuses(), loadRoutes(), loadDrivers()]);
		loading = false;
	});

	async function loadBuses() {
		const { data, error: err } = await supabase
			.from('buses')
			.select('*, routes(id, name, short_code, color)')
			.order('plate');

		if (err) {
			error = friendlyError(err.message);
			return;
		}
		buses = (data ?? []) as unknown as BusRow[];
	}

	async function loadRoutes() {
		const { data, error: err } = await supabase.from('routes').select('*').order('short_code');

		if (err) {
			error ??= friendlyError(err.message);
			return;
		}
		routes = (data ?? []) as BusRoute[];
	}

	async function loadDrivers() {
		const { data, error: err } = await supabase
			.from('profiles')
			.select('id, full_name')
			.eq('role', 'driver')
			.order('full_name');

		if (err) {
			error ??= friendlyError(err.message);
			return;
		}
		drivers = (data ?? []) as Driver[];
	}

	function resetForm() {
		form = {
			plate: '',
			route_id: '',
			capacity: 40,
			status: 'inactive',
			bus_type: '',
			direction: 'ida',
			driver_id: ''
		};
	}

	async function createBus(event: SubmitEvent) {
		event.preventDefault();
		error = null;
		notice = null;

		const plate = form.plate.trim().toUpperCase();
		const driverId = form.driver_id || null;
		const previous = driverId ? buses.find((row) => row.driver_id === driverId) : undefined;

		if (
			previous &&
			!confirm(`Ese conductor ya está en ${previous.plate}. ¿Reasignarlo a ${plate}?`)
		) {
			return;
		}

		saving = true;

		const { error: err } = await supabase.from('buses').insert({
			plate,
			route_id: form.route_id || null,
			capacity: form.capacity,
			status: form.status,
			bus_type: form.bus_type || null,
			direction: form.direction,
			driver_id: driverId
		});

		saving = false;

		if (err) {
			error = friendlyError(err.message);
			return;
		}

		if (previous) {
			const { error: clearErr } = await supabase
				.from('buses')
				.update({ driver_id: null, updated_at: new Date().toISOString() })
				.eq('id', previous.id);
			if (clearErr) error = friendlyError(clearErr.message);
		}

		notice = `Bus ${plate} registrado.`;
		resetForm();
		showForm = false;
		await loadBuses();
	}

	async function updateStatus(bus: BusRow, status: BusStatus) {
		error = null;
		notice = null;

		const { error: err } = await supabase
			.from('buses')
			.update({ status, updated_at: new Date().toISOString() })
			.eq('id', bus.id);

		if (err) {
			error = friendlyError(err.message);
			return;
		}

		bus.status = status;
		notice = `${bus.plate}: ${BUS_STATUS_LABEL[status].toLowerCase()}.`;
	}

	async function updateRoute(bus: BusRow, routeId: string) {
		error = null;
		notice = null;

		const { error: err } = await supabase
			.from('buses')
			.update({ route_id: routeId || null, updated_at: new Date().toISOString() })
			.eq('id', bus.id);

		if (err) {
			error = friendlyError(err.message);
			return;
		}

		bus.route_id = routeId || null;
		bus.routes = routes.find((route) => route.id === routeId) ?? null;
	}

	async function updateBusType(bus: BusRow, busType: string) {
		error = null;
		notice = null;

		const { error: err } = await supabase
			.from('buses')
			.update({ bus_type: busType || null, updated_at: new Date().toISOString() })
			.eq('id', bus.id);

		if (err) {
			error = friendlyError(err.message);
			return;
		}

		bus.bus_type = (busType || null) as BusType | null;
	}

	async function updateDirection(bus: BusRow, direction: RouteDirection) {
		error = null;
		notice = null;

		const { error: err } = await supabase
			.from('buses')
			.update({ direction, updated_at: new Date().toISOString() })
			.eq('id', bus.id);

		if (err) {
			error = friendlyError(err.message);
			return;
		}

		bus.direction = direction;
	}

	async function assignDriver(bus: BusRow, driverId: string, select?: HTMLSelectElement) {
		error = null;
		notice = null;
		const next = driverId || null;

		if (!next) {
			await updateDriver(bus, null);
			if (select && (bus.driver_id ?? '') !== '') select.value = bus.driver_id ?? '';
			return;
		}

		const previous = buses.find((row) => row.driver_id === next && row.id !== bus.id);
		if (
			previous &&
			!confirm(`Ese conductor ya está en ${previous.plate}. ¿Reasignarlo a ${bus.plate}?`)
		) {
			if (select) select.value = bus.driver_id ?? '';
			return;
		}

		if (previous) {
			const { error: err } = await supabase
				.from('buses')
				.update({ driver_id: null, updated_at: new Date().toISOString() })
				.eq('id', previous.id);

			if (err) {
				error = friendlyError(err.message);
				return;
			}
			previous.driver_id = null;
		}

		await updateDriver(bus, next);
		if (select && (bus.driver_id ?? '') !== next) select.value = bus.driver_id ?? '';
	}

	async function updateDriver(bus: BusRow, driverId: string | null) {
		const { error: err } = await supabase
			.from('buses')
			.update({ driver_id: driverId, updated_at: new Date().toISOString() })
			.eq('id', bus.id);

		if (err) {
			error = friendlyError(err.message);
			return;
		}

		bus.driver_id = driverId;
		if (!driverId) {
			notice = `${bus.plate}: sin conductor.`;
			return;
		}
		const driver = drivers.find((row) => row.id === driverId);
		notice = `${bus.plate}: ${driver?.full_name ?? 'conductor asignado'}.`;
	}

	function driverName(driverId: string | null): string {
		if (!driverId) return '-';
		return drivers.find((driver) => driver.id === driverId)?.full_name ?? driverId.slice(0, 8);
	}

	async function removeBus(bus: BusRow) {
		if (!confirm(`¿Eliminar el bus ${bus.plate}? Esta acción no se puede deshacer.`)) return;

		error = null;
		notice = null;

		const { error: err } = await supabase.from('buses').delete().eq('id', bus.id);
		if (err) {
			error = friendlyError(err.message);
			return;
		}

		buses = buses.filter((row) => row.id !== bus.id);
		notice = `Bus ${bus.plate} eliminado.`;
	}
</script>

<div class="h-full overflow-y-auto p-4 sm:p-6">
	<header class="mb-5 flex flex-wrap items-end justify-between gap-3">
		<div>
			<p class="text-[10px] tracking-[0.18em] text-muted uppercase">Operación</p>
			<h1 class="mt-1 text-xl font-semibold tracking-tight">Flota</h1>
			<p class="mt-0.5 text-[11px] text-muted">
				{buses.length}
				{buses.length === 1 ? 'bus registrado' : 'buses registrados'}
			</p>
		</div>

		{#if session.canManage}
			<button
				type="button"
				onclick={() => (showForm = !showForm)}
				class="rounded-md bg-live px-3 py-1.5 text-[11px] font-semibold text-page transition hover:bg-live/90"
			>
				{showForm ? 'Cancelar' : '+ Nuevo bus'}
			</button>
		{:else}
			<span
				class="rounded-md border border-warn/30 bg-warn/10 px-2.5 py-1 text-[10px] font-medium text-warn"
			>
				Tu rol no permite editar la flota
			</span>
		{/if}
	</header>

	{#if error}
		<p class="mb-4 rounded-md border border-warn/40 bg-warn/10 px-3 py-2 text-[11px] text-warn">
			{error}
		</p>
	{/if}
	{#if notice}
		<p class="mb-4 rounded-md border border-ok/40 bg-ok/10 px-3 py-2 text-[11px] text-ok">
			{notice}
		</p>
	{/if}

	{#if showForm && session.canManage}
		<form
			onsubmit={createBus}
			class="mb-5 grid grid-cols-1 gap-3 rounded-md border border-hairline bg-panel p-4 sm:grid-cols-2 lg:grid-cols-4"
		>
			<div class="lg:col-span-1">
				<label for="plate" class="mb-1 block text-[10px] text-muted">Placa</label>
				<input
					id="plate"
					required
					maxlength="10"
					bind:value={form.plate}
					placeholder="T1A-234"
					class="w-full rounded-md border border-hairline bg-raised px-2.5 py-1.5 text-[11px] text-ink uppercase placeholder:text-muted/60 placeholder:normal-case focus:border-live focus:ring-0"
				/>
			</div>

			<div class="lg:col-span-1">
				<label for="route" class="mb-1 block text-[10px] text-muted">Ruta</label>
				<div class="relative">
					<select
						id="route"
						bind:value={form.route_id}
						class="w-full appearance-none rounded-md border border-hairline bg-raised py-1.5 pr-7 pl-2.5 text-[11px] text-ink focus:border-white/20 focus:ring-0"
					>
						<option value="">Sin asignar</option>
						{#each routes as route (route.id)}
							<option value={route.id}>{route.short_code} · {route.name}</option>
						{/each}
					</select>
					<ChevronDown
						class="pointer-events-none absolute top-1/2 right-2 h-3.5 w-3.5 -translate-y-1/2 text-muted"
					/>
				</div>
			</div>

			<div>
				<label for="capacity" class="mb-1 block text-[10px] text-muted">Capacidad</label>
				<input
					id="capacity"
					type="number"
					min="1"
					max="120"
					bind:value={form.capacity}
					class="w-full rounded-md border border-hairline bg-raised px-2.5 py-1.5 text-[11px] text-ink focus:border-live focus:ring-0"
				/>
			</div>

			<div>
				<label for="status" class="mb-1 block text-[10px] text-muted">Estado</label>
				<div class="relative">
					<select
						id="status"
						bind:value={form.status}
						class="w-full appearance-none rounded-md border border-hairline bg-raised py-1.5 pr-7 pl-2.5 text-[11px] text-ink focus:border-white/20 focus:ring-0"
					>
						{#each STATUSES as status (status)}
							<option value={status}>{BUS_STATUS_LABEL[status]}</option>
						{/each}
					</select>
					<ChevronDown
						class="pointer-events-none absolute top-1/2 right-2 h-3.5 w-3.5 -translate-y-1/2 text-muted"
					/>
				</div>
			</div>

			<div>
				<label for="bus-type" class="mb-1 block text-[10px] text-muted">Tipo</label>
				<div class="relative">
					<select
						id="bus-type"
						bind:value={form.bus_type}
						class="w-full appearance-none rounded-md border border-hairline bg-raised py-1.5 pr-7 pl-2.5 text-[11px] text-ink focus:border-white/20 focus:ring-0"
					>
						<option value="">Sin definir</option>
						{#each BUS_TYPE_VALUES as type (type)}
							<option value={type}>{BUS_TYPE_LABEL[type]}</option>
						{/each}
					</select>
					<ChevronDown
						class="pointer-events-none absolute top-1/2 right-2 h-3.5 w-3.5 -translate-y-1/2 text-muted"
					/>
				</div>
			</div>

			<div>
				<label for="bus-direction" class="mb-1 block text-[10px] text-muted">Sentido</label>
				<div class="relative">
					<select
						id="bus-direction"
						bind:value={form.direction}
						class="w-full appearance-none rounded-md border border-hairline bg-raised py-1.5 pr-7 pl-2.5 text-[11px] text-ink focus:border-white/20 focus:ring-0"
					>
						<option value="ida">{DIRECTION_LABEL.ida}</option>
						<option value="vuelta">{DIRECTION_LABEL.vuelta}</option>
					</select>
					<ChevronDown
						class="pointer-events-none absolute top-1/2 right-2 h-3.5 w-3.5 -translate-y-1/2 text-muted"
					/>
				</div>
			</div>

			<div>
				<label for="driver" class="mb-1 block text-[10px] text-muted">Conductor</label>
				<div class="relative">
					<select
						id="driver"
						bind:value={form.driver_id}
						class="w-full appearance-none rounded-md border border-hairline bg-raised py-1.5 pr-7 pl-2.5 text-[11px] text-ink focus:border-white/20 focus:ring-0"
					>
						<option value="">Sin asignar</option>
						{#each drivers as driver (driver.id)}
							<option value={driver.id}>{driver.full_name || driver.id.slice(0, 8)}</option>
						{/each}
					</select>
					<ChevronDown
						class="pointer-events-none absolute top-1/2 right-2 h-3.5 w-3.5 -translate-y-1/2 text-muted"
					/>
				</div>
			</div>

			<div class="flex items-end">
				<button
					type="submit"
					disabled={saving}
					class="w-full rounded-md border border-hairline bg-raised px-3 py-1.5 text-[11px] font-medium text-ink transition hover:bg-white/[0.06] disabled:opacity-60"
				>
					{saving ? 'Guardando…' : 'Registrar bus'}
				</button>
			</div>
		</form>
	{/if}

	{#if loading}
		<p class="py-10 text-center text-[11px] text-muted">Cargando flota…</p>
	{:else if buses.length === 0}
		<div class="rounded-md border border-dashed border-hairline px-4 py-10 text-center">
			<p class="text-sm text-ink">Todavía no hay buses registrados.</p>
			<p class="mt-1 text-[11px] text-muted">
				Crea el primero o aplica el seed data de la sección 7.5 del plan.
			</p>
		</div>
	{:else}
		<div class="overflow-x-auto rounded-md border border-hairline">
			<table class="w-full min-w-[900px] text-left text-[11px]">
				<thead class="bg-raised text-[10px] tracking-wide text-muted uppercase">
					<tr>
						<th class="px-3 py-2 font-medium">Placa</th>
						<th class="px-3 py-2 font-medium">Ruta</th>
						<th class="px-3 py-2 font-medium">Capacidad</th>
						<th class="px-3 py-2 font-medium">Tipo / sentido</th>
						<th class="px-3 py-2 font-medium">Estado</th>
						<th class="px-3 py-2 font-medium">Conductor</th>
						<th class="px-3 py-2 text-right font-medium">Acciones</th>
					</tr>
				</thead>
				<tbody class="divide-y divide-hairline">
					{#each buses as bus (bus.id)}
						<tr class="transition hover:bg-white/[0.02]">
							<td class="px-3 py-2 font-medium text-ink">{bus.plate}</td>
							<td class="px-3 py-2">
								{#if session.canManage}
									<div class="relative inline-block">
										<select
											value={bus.route_id ?? ''}
											onchange={(event) =>
												updateRoute(bus, (event.currentTarget as HTMLSelectElement).value)}
											class="w-48 appearance-none rounded border border-hairline bg-raised py-1 pr-6 pl-1.5 text-[10px] text-ink focus:border-white/20 focus:ring-0"
										>
											<option value="">Sin asignar</option>
											{#each routes as route (route.id)}
												<option value={route.id}>{route.short_code} · {route.name}</option>
											{/each}
										</select>
										<ChevronDown
											class="pointer-events-none absolute top-1/2 right-1.5 h-3 w-3 -translate-y-1/2 text-muted"
										/>
									</div>
								{:else}
									<span class="text-muted">
										{bus.routes ? `${bus.routes.short_code} · ${bus.routes.name}` : 'Sin asignar'}
									</span>
								{/if}
							</td>
							<td class="px-3 py-2 text-muted tabular-nums">{bus.capacity}</td>
							<td class="px-3 py-2">
								{#if session.canManage}
									<div class="flex items-center gap-1.5">
										<div class="relative inline-block">
											<select
												value={bus.bus_type ?? ''}
												onchange={(event) =>
													updateBusType(bus, (event.currentTarget as HTMLSelectElement).value)}
												class="appearance-none rounded border border-hairline bg-raised py-1 pr-5 pl-1.5 text-[10px] text-ink focus:border-white/20 focus:ring-0"
											>
												<option value="">Tipo -</option>
												{#each BUS_TYPE_VALUES as type (type)}
													<option value={type}>{BUS_TYPE_LABEL[type]}</option>
												{/each}
											</select>
											<ChevronDown
												class="pointer-events-none absolute top-1/2 right-1 h-3 w-3 -translate-y-1/2 text-muted"
											/>
										</div>
										<div class="relative inline-block">
											<select
												value={bus.direction}
												onchange={(event) =>
													updateDirection(
														bus,
														(event.currentTarget as HTMLSelectElement).value as RouteDirection
													)}
												class="appearance-none rounded border border-hairline bg-raised py-1 pr-5 pl-1.5 text-[10px] text-ink focus:border-white/20 focus:ring-0"
											>
												<option value="ida">Ida</option>
												<option value="vuelta">Vuelta</option>
											</select>
											<ChevronDown
												class="pointer-events-none absolute top-1/2 right-1 h-3 w-3 -translate-y-1/2 text-muted"
											/>
										</div>
									</div>
								{:else}
									<span class="text-muted">
										{bus.bus_type ? BUS_TYPE_LABEL[bus.bus_type] : 'Sin tipo'} · {DIRECTION_LABEL[
											bus.direction
										]}
									</span>
								{/if}
							</td>
							<td class="px-3 py-2">
								{#if session.canManage}
									<div class="relative inline-block">
										<select
											value={bus.status}
											onchange={(event) =>
												updateStatus(
													bus,
													(event.currentTarget as HTMLSelectElement).value as BusStatus
												)}
											class="appearance-none rounded border py-1 pr-6 pl-1.5 text-[10px] focus:border-white/20 focus:ring-0 {bus.status ===
											'active'
												? 'border-ok/30 bg-ok/10 text-ok'
												: bus.status === 'maintenance'
													? 'border-warn/30 bg-warn/10 text-warn'
													: 'border-hairline bg-raised text-muted'}"
										>
											{#each STATUSES as status (status)}
												<option value={status}>{BUS_STATUS_LABEL[status]}</option>
											{/each}
										</select>
										<ChevronDown
											class="pointer-events-none absolute top-1/2 right-1.5 h-3 w-3 -translate-y-1/2 text-muted"
										/>
									</div>
								{:else}
									<span
										class="rounded border px-2 py-0.5 text-[10px] {bus.status === 'active'
											? 'border-ok/30 text-ok'
											: bus.status === 'maintenance'
												? 'border-warn/30 text-warn'
												: 'border-hairline text-muted'}"
									>
										{BUS_STATUS_LABEL[bus.status]}
									</span>
								{/if}
							</td>
							<td class="px-3 py-2">
								{#if session.canManage}
									<div class="relative inline-block">
										<select
											value={bus.driver_id ?? ''}
											onchange={(event) => {
												const select = event.currentTarget as HTMLSelectElement;
												void assignDriver(bus, select.value, select);
											}}
											class="w-44 appearance-none rounded border border-hairline bg-raised py-1 pr-6 pl-1.5 text-[10px] text-ink focus:border-white/20 focus:ring-0"
										>
											<option value="">Sin asignar</option>
											{#each drivers as driver (driver.id)}
												<option value={driver.id}>
													{driver.full_name || driver.id.slice(0, 8)}
												</option>
											{/each}
											{#if bus.driver_id && !drivers.some((driver) => driver.id === bus.driver_id)}
												<option value={bus.driver_id}>
													{bus.driver_id.slice(0, 8)} (sin perfil)
												</option>
											{/if}
										</select>
										<ChevronDown
											class="pointer-events-none absolute top-1/2 right-1.5 h-3 w-3 -translate-y-1/2 text-muted"
										/>
									</div>
								{:else}
									<span class="text-muted">{driverName(bus.driver_id)}</span>
								{/if}
							</td>
							<td class="px-3 py-2 text-right">
								{#if session.canManage}
									<button
										type="button"
										onclick={() => removeBus(bus)}
										class="rounded px-2 py-1 text-[10px] text-muted transition hover:bg-warn/10 hover:text-warn"
									>
										Eliminar
									</button>
								{:else}
									<span class="text-[10px] text-muted">—</span>
								{/if}
							</td>
						</tr>
					{/each}
				</tbody>
			</table>
		</div>
	{/if}

	<p class="mt-4 text-[10px] text-muted">
		Los conductores salen de Supabase Auth y necesitan su fila en
		<code>profiles</code> con <code>role = 'driver'</code>. Si no aparece en la lista, crea o
		corrige ese perfil. Un conductor queda en un solo bus: al reasignarlo se libera el anterior. Los
		cambios de estado se propagan al panel sin recargar si habilitas Realtime en
		<code>buses</code>.
	</p>
</div>
