<script lang="ts">
	import { ArrowDownToLine, ArrowUpRight } from '@lucide/svelte';
	import logoMark from '#lib/assets/brand/logo-icon-256.png';
	import LandingMap from '#lib/components/LandingMap.svelte';

	const downloadUrl =
		((import.meta.env.VITE_APP_DOWNLOAD_URL as string | undefined) ?? '').trim() ||
		'https://github.com/NexusOnePlus/tacna-movil/releases/latest/download/tacna-movil.apk';
</script>

<svelte:head>
	<title>Tacna Móvil · Tu próximo bus, en el mapa</title>
	<meta
		name="description"
		content="Rutas de bus de Tacna, búsqueda por voz y mapa sin conexión en Android."
	/>
	<meta name="theme-color" content="#16231c" />
	<meta property="og:type" content="website" />
	<meta property="og:title" content="Tacna Móvil" />
</svelte:head>

<div class="landing">
	<a class="skip" href="#contenido">Saltar al contenido</a>
	<header class="wrap">
		<img src={logoMark} alt="" width="36" height="36" />
		<span>Tacna Móvil</span>
	</header>

	<main class="wrap" id="contenido">
		<section class="hero" aria-labelledby="hero-title">
			<h1 id="hero-title">Tu próximo bus,<br />en el mapa<span>.</span></h1>
			<p>Rutas de Tacna, búsqueda por voz y mapa sin conexión.</p>
			<!-- eslint-disable-next-line svelte/no-navigation-without-resolve -- Descarga externa configurada por el proyecto. -->
			<a class="download" href={downloadUrl} rel="noopener"
				><ArrowDownToLine size={18} aria-hidden="true" /> Descargar para Android</a
			>
		</section>
		<LandingMap />
	</main>

	<footer class="wrap">
		<div>
			<a href="https://www.openstreetmap.org/copyright">© OpenStreetMap</a> ·
			<a href="https://protomaps.com/">Protomaps</a>
		</div>
		<a class="release" href="https://github.com/NexusOnePlus/tacna-movil/releases"
			>Versiones <ArrowUpRight size={13} aria-hidden="true" /></a
		>
	</footer>
</div>

<style>
	.landing {
		position: relative;
		display: flex;
		flex-direction: column;
		min-height: 100svh;
		isolation: isolate;
		background: #16231c;
		color: #f8faf4;
		font-family: Inter, ui-sans-serif, system-ui, sans-serif;
	}
	.wrap {
		width: min(calc(100% - 40px), 1160px);
		margin-inline: auto;
	}
	a {
		color: inherit;
		text-decoration: none;
	}
	a:focus-visible {
		outline: 3px solid #efffb9;
		outline-offset: 4px;
	}
	.skip {
		position: absolute;
		top: -100px;
		left: 18px;
		z-index: 2;
		padding: 10px;
		background: #192822;
	}
	.skip:focus {
		top: 12px;
	}
	header {
		display: flex;
		align-items: center;
		gap: 10px;
		min-height: 75px;
		border-bottom: 1px solid #ffffff36;
		font-size: 17px;
		font-weight: 750;
	}
	header img {
		border-radius: 9px;
	}
	main {
		flex: 1;
		display: flex;
		flex-direction: column;
		justify-content: space-between;
	}
	.hero {
		text-align: center;
		padding-block: clamp(40px, 8vh, 92px) 24px;
	}
	h1,
	p {
		margin: 0;
	}
	h1 {
		font-size: clamp(46px, 8.5vw, 113px);
		font-weight: 770;
		letter-spacing: -0.08em;
		line-height: 0.93;
	}
	h1 span {
		color: #d9ed9b;
	}
	p {
		margin: 18px auto 20px;
		max-width: 34ch;
		color: #f1f5eb;
		font-size: clamp(15px, 1.6vw, 19px);
		line-height: 1.5;
		text-wrap: pretty;
	}
	.download {
		display: inline-flex;
		align-items: center;
		justify-content: center;
		gap: 9px;
		min-height: 46px;
		padding: 10px 17px;
		border-radius: 999px;
		background: #e4f5ae;
		color: #15231b;
		font-size: 14px;
		font-weight: 750;
	}
	.download:hover {
		background: #f0fcce;
	}
	footer {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		justify-content: space-between;
		gap: 8px;
		padding: 14px 0 22px;
		font-size: 11px;
	}
	footer div,
	.release {
		width: fit-content;
		border-radius: 9px;
		background: #16231cd9;
		padding: 5px 8px;
	}
	footer a:hover {
		text-decoration: underline;
	}
	.release {
		display: inline-flex;
		align-items: center;
		gap: 4px;
	}
	@media (max-width: 500px) {
		.wrap {
			width: calc(100% - 32px);
		}
		header {
			min-height: 62px;
		}
	}
</style>
