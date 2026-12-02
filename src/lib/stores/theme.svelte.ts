export type Theme = 'light' | 'dark';

class ThemeStore {
	current = $state<Theme>('light');
	private started = false;

	/** Sincroniza el estado con el atributo que fijó app.html antes del paint. */
	init(): void {
		if (this.started) return;
		this.started = true;
		this.current = document.documentElement.dataset.theme === 'dark' ? 'dark' : 'light';
	}

	set(theme: Theme): void {
		this.current = theme;
		document.documentElement.dataset.theme = theme;
		try {
			localStorage.setItem('theme', theme);
		} catch {
			// Modo privado sin almacenamiento: el tema dura la sesión.
		}
	}

	toggle(): void {
		this.set(this.current === 'dark' ? 'light' : 'dark');
	}
}

export const theme = new ThemeStore();
