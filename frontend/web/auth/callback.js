// Same-page bridge for oidc 5 / OidcWebStore. The library validates state,
// issuer, nonce, PKCE and tokens after resuming the app. No token is parsed here.
(() => {
  'use strict';
  try {
    const state = new URL(location.href).searchParams.get('state');
    if (!state) throw new Error('Missing callback state');
    const saved = JSON.parse(localStorage.getItem('oidc.state.' + state));
    if (!saved || saved.options?.webLaunchMode !== 'samePage') {
      throw new Error('No matching same-page request');
    }
    const original = new URL(saved.original_uri);
    if (original.origin !== location.origin) throw new Error('Invalid return origin');
    const indexKey = 'oidc.keys.response.state';
    const keys = JSON.parse(localStorage.getItem(indexKey) || '[]');
    if (!Array.isArray(keys)) throw new Error('Invalid callback index');
    localStorage.setItem('oidc.response.state.' + state, location.href);
    localStorage.setItem(indexKey, JSON.stringify([...new Set([...keys, state])]));
    location.replace(original.href);
  } catch (_) {
    // Do not display or log provider descriptions, codes or URL parameters.
    document.getElementById('status').textContent =
      'Autentificarea nu a putut fi finalizată. Revino în aplicație și încearcă din nou.';
  }
})();
