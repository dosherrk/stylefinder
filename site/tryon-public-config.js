/* Public, non-secret settings for the try-on UI.
 * Fill the site key only after the matching TURNSTILE secret is installed in
 * Supabase Edge Function secrets. The public gate is deliberately closed while
 * the try-on rollout is paused. Keep this file free of secret values.
 */
window.StyleSenseTryOnConfig = Object.freeze({
  enabled: false,
  turnstileSiteKey: "0x4AAAAAAGsaoEyMIMyKOv8Z",
});
