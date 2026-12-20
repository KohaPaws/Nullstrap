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
  if (!window.matchMedia('(prefers-reduced-motion: reduce)').matches && 'IntersectionObserver' in window && Element.prototype.animate) {
    const observer = new IntersectionObserver(entries => {
      entries.forEach(entry => {
        if (!entry.isIntersecting) return;
        entry.target.animate([{opacity: 0, transform: 'translateY(12px)'}, {opacity: 1, transform: 'translateY(0)'}], {duration: 550, easing: 'cubic-bezier(.2,.8,.2,1)'});
        observer.unobserve(entry.target);
      });
    }, {threshold: 0, rootMargin: '0px 0px -32px 0px'});
    document.querySelectorAll('.intro > *, .document h2').forEach(element => observer.observe(element));
  }
})();
