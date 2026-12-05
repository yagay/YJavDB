(function () {
  'use strict';
  // Do not inspect form values, cookies, usernames or other account contents.
  const path = location.pathname || new URL(location.href).pathname;
  const loginRoute = /^\/(?:login|sign_in|users\/sign_in)\/?$/i.test(path);
  const logout = document.querySelector('a[href="/logout"],a[href^="/logout?"],a[href="/users/sign_out"],a[href^="/users/sign_out?"],form[action="/logout"],form[action="/users/sign_out"],a[href$="/logout"],a[href$="/users/sign_out"]');
  const password = document.querySelector('input[type="password"]');
  if (loginRoute && password) return JSON.stringify('signed_out');
  if (logout) return JSON.stringify('signed_in');
  const signIn = document.querySelector('header a[href="/login"],nav a[href="/login"],.navbar a[href="/login"],header a[href="/users/sign_in"],nav a[href="/users/sign_in"],.navbar a[href="/users/sign_in"]');
  if (signIn) return JSON.stringify('signed_out');
  return JSON.stringify('unknown');
})();