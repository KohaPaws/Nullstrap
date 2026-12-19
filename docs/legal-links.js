/* Add policy links without changing the existing site's layout. */
document.addEventListener('DOMContentLoaded', () => {
  const footer = document.querySelector('footer');
  if (!footer) return;
  const nav = document.createElement('nav');
  nav.setAttribute('aria-label', 'Legal');
  nav.style.cssText = 'display:flex;flex-wrap:wrap;justify-content:center;gap:8px 24px;padding:18px 24px 28px;font-size:14px';
  for (const [label, url] of [['Privacy policy', 'privacy.html'], ['Terms of service', 'terms.html']]) {
    const link = document.createElement('a');
    link.href = url;
    link.textContent = label;
    link.style.cssText = 'display:inline-flex;align-items:center;min-height:44px;color:#ddd;text-decoration:underline;text-underline-offset:4px';
    nav.append(link);
  }
  footer.append(nav);
});
