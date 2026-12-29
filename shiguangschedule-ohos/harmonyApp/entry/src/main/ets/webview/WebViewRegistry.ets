import { webview } from '@kit.ArkWeb';

/** WebView 实例状态。 */
export class WebViewEntry {
  controller: webview.WebviewController;
  bridgeScript: string;
  desktopUserAgent: string;
  isDesktopMode: boolean;
  /** 控制器是否已绑定到 Web 组件。 */
  attached: boolean = false;
  loadedUrl: string = '';
  sslHandlers: Map<string, SslErrorHandler> = new Map<string, SslErrorHandler>();

  constructor(
    controller: webview.WebviewController,
    bridgeScript: string,
    desktopUserAgent: string,
    isDesktopMode: boolean
  ) {
    this.controller = controller;
    this.bridgeScript = bridgeScript;
    this.desktopUserAgent = desktopUserAgent;
    this.isDesktopMode = isDesktopMode;
  }
}

/** 按 instanceId 管理 WebView 实例。 */
const entries: Map<string, WebViewEntry> = new Map<string, WebViewEntry>();
/** 组件挂载前收到的 URL。 */
const pendingUrls: Map<string, string> = new Map<string, string>();
let sslSeq: number = 0;

export function registerWebView(instanceId: string, entry: WebViewEntry): void {
  entries.set(instanceId, entry);
}

export function unregisterWebView(instanceId: string): WebViewEntry | undefined {
  const entry: WebViewEntry | undefined = entries.get(instanceId);
  if (entry !== undefined) {
    entry.sslHandlers.clear();
    entries.delete(instanceId);
  }
  return entry;
}

export function getWebView(instanceId: string): WebViewEntry | undefined {
  return entries.get(instanceId);
}

export function setPendingUrl(instanceId: string, url: string): void {
  pendingUrls.set(instanceId, url);
}

export function takePendingUrl(instanceId: string): string | undefined {
  const url: string | undefined = pendingUrls.get(instanceId);
  if (url !== undefined) {
    pendingUrls.delete(instanceId);
  }
  return url;
}

export function saveSslHandler(instanceId: string, handler: SslErrorHandler): string {
  const sslErrorId: string = `ssl_${instanceId}_${++sslSeq}`;
  const entry: WebViewEntry | undefined = entries.get(instanceId);
  if (entry !== undefined) {
    entry.sslHandlers.set(sslErrorId, handler);
  }
  return sslErrorId;
}

export function takeSslHandler(sslErrorId: string): SslErrorHandler | undefined {
  for (const entry of entries.values()) {
    const handler: SslErrorHandler | undefined = entry.sslHandlers.get(sslErrorId);
    if (handler !== undefined) {
      entry.sslHandlers.delete(sslErrorId);
      return handler;
    }
  }
  return undefined;
}
