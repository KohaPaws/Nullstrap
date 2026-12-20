(() => {
  const root = document.documentElement;
  const toggle = document.querySelector('.theme-toggle');
  function setTheme(theme) {
    root.dataset.theme = theme;
    const light = theme === 'light';
    toggle.textContent = light ? '☾' : '☼';
    toggle.setAttribute('aria-label', `Switch to ${light ? 'dark' : 'light'} mode`);
    try { localStorage.setItem('nullstrap-theme', theme); } catch (_) {}
  }
  try { if (localStorage.getItem('nullstrap-theme') === 'light') setTheme('light'); } catch (_) {}
  toggle.addEventListener('click', () => setTheme(root.dataset.theme === 'dark' ? 'light' : 'dark'));
})();
