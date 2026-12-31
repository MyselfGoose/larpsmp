/** Turns a stored user-agent string into "Firefox on Windows". Never shows the raw string. */
export function describeBrowser(ua: string | null | undefined): string {
  if (!ua) return "Unknown browser";
  const browser =
    /Edg\//.test(ua) ? "Edge" :
    /OPR\/|Opera/.test(ua) ? "Opera" :
    /Firefox\//.test(ua) ? "Firefox" :
    /HeadlessChrome/.test(ua) ? "Headless Chrome" :
    /Chrome\/|CriOS\//.test(ua) ? "Chrome" :
    /Safari\//.test(ua) ? "Safari" :
    /curl|node|undici|python/i.test(ua) ? "Script or tool" : "Browser";
  const os =
    /iPhone|iPad|iPod/.test(ua) ? "iOS" :
    /Android/.test(ua) ? "Android" :
    /Windows/.test(ua) ? "Windows" :
    /Mac OS X|Macintosh/.test(ua) ? "macOS" :
    /CrOS/.test(ua) ? "ChromeOS" :
    /Linux|X11/.test(ua) ? "Linux" : null;
  return os ? `${browser} on ${os}` : browser;
}
