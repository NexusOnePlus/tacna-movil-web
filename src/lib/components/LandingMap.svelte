<script lang="ts">
	import { LocateFixed, Minus, Plus } from '@lucide/svelte';
	import { asset } from '$app/paths';

	import { landingRoutes } from '#lib/components/landing-routes';
	const mapImage = asset('landing/tacna-demo-streets.webp');
	let selected = $state(0);
	let zoom = $state(1);
	const current = $derived(landingRoutes[selected]);
	const moveZoom = (change: number) => {
		zoom = Math.round(Math.min(1.6, Math.max(1, zoom + change)) * 100) / 100;
	};
</script>

<div class="stage">
	<div class="map-ui">
		<div class="visual" style:--zoom={zoom} aria-hidden="true">
			<img src={mapImage} alt="" width="1100" height="600" />
			<svg viewBox="0 0 1100 600" preserveAspectRatio="xMidYMid slice">
				{#each landingRoutes as example, i (example.code)}
					<path
						d={example.path}
						fill="none"
						stroke={example.color}
						stroke-width={selected === i ? 9 : 4}
						opacity={selected === i ? '.14' : '.28'}
						stroke-linecap="round"
						stroke-linejoin="round"
						vector-effect="non-scaling-stroke"
					/>
				{/each}
				<path
					d={current.path}
					fill="none"
					stroke={current.color}
					stroke-width="3.5"
					data-route={current.code}
					stroke-linecap="round"
					stroke-linejoin="round"
					vector-effect="non-scaling-stroke"
				/>
			</svg>
		</div>

		<div class="map-actions" role="group" aria-label="Zoom de la vista previa">
			<button
				type="button"
				onclick={() => moveZoom(0.2)}
				disabled={zoom >= 1.6}
				aria-label="Acercar"><Plus size={17} /></button
			>
			<button type="button" onclick={() => moveZoom(-0.2)} disabled={zoom <= 1} aria-label="Alejar"
				><Minus size={17} /></button
			>
			<button
				type="button"
				onclick={() => (zoom = 1)}
				disabled={zoom <= 1}
				aria-label="Restablecer la vista"><LocateFixed size={16} /></button
			>
		</div>
	</div>
	<div class="selector" role="group" aria-label="Seleccionar línea de bus">
		{#each landingRoutes as example, i (example.code)}
			<button
				type="button"
				aria-pressed={selected === i}
				aria-label={example.label}
				style:--accent={example.color}
				onclick={() => (selected = i)}
			>
				<span>{example.code}</span>
			</button>
		{/each}
	</div>
</div>

<style>
	.stage {
		display: grid;
		gap: 12px;
	}
	.map-ui {
		position: relative;
		min-height: clamp(125px, 31vh, 425px);
		text-align: left;
	}
	.visual {
		position: fixed;
		inset: 0;
		z-index: -2;
		overflow: hidden;
		pointer-events: none;
		background: #27372e;
		transform: scale(var(--zoom));
		transition: transform 0.28s ease;
	}
	.visual::after {
		content: '';
		position: absolute;
		inset: 0;
		background: linear-gradient(180deg, #101e17c9, #111e178c 37%, #111e171c 72%, #111e1752);
	}
	.visual img,
	.visual svg {
		position: absolute;
		inset: 0;
		width: 100%;
		height: 100%;
		object-fit: cover;
	}
	.map-actions {
		position: absolute;
		right: clamp(8px, 2vw, 22px);
		bottom: 0;
		display: grid;
		gap: 5px;
	}
	button {
		font: inherit;
		cursor: pointer;
	}
	button:focus-visible {
		outline: 3px solid #efffb9;
		outline-offset: 3px;
	}
	.map-actions button {
		display: grid;
		place-items: center;
		width: 35px;
		height: 35px;
		border-radius: 50%;
		background: #f3f6eb;
		color: #182620;
		border: 1px solid #edf1e7;
	}
	.map-actions button:disabled {
		opacity: 0.63;
		cursor: default;
	}
	.selector {
		display: flex;
		flex-wrap: wrap;
		justify-content: center;
		gap: 6px;
		margin: 0;
	}
	.selector button {
		display: flex;
		align-items: center;
		gap: 5px;
		min-height: 43px;
		padding: 5px 10px;
		border: 1px solid #a0aa9d;
		border-radius: 999px;
		background: #edf1e8;
		color: #25332c;
		font-size: 12px;
		font-weight: 680;
	}
	.selector button[aria-pressed='true'] {
		border-color: #25332c;
		background: #26342c;
		color: white;
	}
	.selector button span {
		display: grid;
		place-items: center;
		width: 21px;
		height: 21px;
		border-radius: 50%;
		background: var(--accent);
		color: #20312a;
		font-weight: 800;
	}
	@media (max-width: 485px) {
		.map-actions button {
			width: 32px;
			height: 32px;
		}
		.selector button {
			font-size: 11px;
			padding-inline: 6px;
		}
	}
	@media (prefers-reduced-motion: reduce) {
		.visual {
			transition: none;
		}
	}
</style>
