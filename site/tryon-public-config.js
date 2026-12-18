/* Public, non-secret switch for the try-on UI.
 * The Edge Function enforces the tester allowlist and account quota server-side.
 * Never place tester emails or provider/Turnstile secrets in this file.
 */
window.StyleSenseTryOnConfig = Object.freeze({
  enabled: true,
  turnstileSiteKey: "0x4AAAAAAGsaoEyMIMyKOv8Z",
});
