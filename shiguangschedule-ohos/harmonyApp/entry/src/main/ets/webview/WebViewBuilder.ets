import { webview } from '@kit.ArkWeb';
import nativeApi from 'libentry.so';
import {
  WebViewEntry,
  registerWebView,
  saveSslHandler,
  takePendingUrl,
  unregisterWebView
} from './WebViewRegistry';

const JS_BRIDGE_NAME: string = '_shiguangNativeBridge';

/** ArkUIView2 互操作参数。 */
export interface OhosWebViewArgs {
  instanceId: string;
  url: string;
  isDesktopMode: boolean;
  bridgeScript: string;
  desktopUserAgent: string;
}

/** JS 到 Native 的消息桥接。 */
class ShiguangJsBridge {
  private instanceId: string;

  constructor(instanceId: string) {
    this.instanceId = instanceId;
  }

  postMessage(jsonMessage: string): void {
    nativeApi.onOhosWebJsMessage(this.instanceId, jsonMessage);
  }
}

/** Compose 互操作组件入口。 */
@Builder
export function shiguangWebViewBuilder(args: OhosWebViewArgs): void {
  ShiguangWebViewComponent({ args: args });
}

@Component
struct ShiguangWebViewComponent {
  @Require args: OhosWebViewArgs;
  private controller: webview.WebviewController = new webview.WebviewController();
  private entry: WebViewEntry | undefined = undefined;

  aboutToAppear(): void {
    this.entry = new WebViewEntry(
      this.controller,
      this.args.bridgeScript,
      this.args.desktopUserAgent,
      this.args.isDesktopMode
    );
    registerWebView(this.args.instanceId, this.entry);
    const pendingUrl: string | undefined = takePendingUrl(this.args.instanceId);
    if (pendingUrl !== undefined && pendingUrl.length > 0) {
      this.entry.loadedUrl = pendingUrl;
    }
  }

  aboutToDisappear(): void {
    if (this.entry !== undefined) {
      this.entry.attached = false;
    }
    try { this.controller.stop(); } catch (err) {}
    try { this.controller.deleteJavaScriptRegister(JS_BRIDGE_NAME); } catch (err) {}
    try { this.controller.clearHistory(); } catch (err) {}
    try { this.controller.removeCache(true); } catch (err) {}
    try { webview.WebCookieManager.clearAllCookiesSync(); } catch (err) {}
    try { webview.WebStorage.deleteAllData(); } catch (err) {}
    unregisterWebView(this.args.instanceId);
    this.entry = undefined;
  }

  private currentUrl(): string {
    try {
      return this.controller.getUrl() || this.entry?.loadedUrl || '';
    } catch (err) {
      return this.entry?.loadedUrl || '';
    }
  }

  /** 注入 Bridge 初始化脚本。 */
  private injectBridgeScript(): void {
    const script: string = this.args.bridgeScript;
    if (script.length === 0) {
      return;
    }
    try {
      this.controller.runJavaScript(script).catch(() => {});
    } catch (err) {
    }
  }

  build() {
    // 使用空 src，由 onControllerAttached 加载目标地址。
    Web({ src: '', controller: this.controller })
      .width('100%')
      .height('100%')
      .javaScriptAccess(true)
      .domStorageAccess(true)
      .mixedMode(MixedMode.All)
      .zoomAccess(true)
      .overviewModeAccess(!this.args.isDesktopMode)
      .runJavaScriptOnDocumentStart([
        { script: this.args.bridgeScript, scriptRules: ['*'] }
      ])
      .onControllerAttached(() => {
        const entry: WebViewEntry | undefined = this.entry;
        if (entry === undefined) {
          return;
        }
        entry.attached = true;
        try {
          this.controller.registerJavaScriptProxy(
            new ShiguangJsBridge(this.args.instanceId),
            JS_BRIDGE_NAME,
            ['postMessage']
          );
        } catch (err) {
        }
        // 控制器就绪后注入初始化脚本。
        this.injectBridgeScript();
        try {
          if (entry.isDesktopMode) {
            this.controller.setCustomUserAgent(entry.desktopUserAgent);
          }
        } catch (err) {
        }
        // 加载初始 URL。
        const initialUrl: string = entry.loadedUrl || this.args.url;
        if (initialUrl.length > 0 && initialUrl !== 'about:blank') {
          entry.loadedUrl = initialUrl;
          try {
            this.controller.loadUrl(initialUrl);
          } catch (err) {
          }
        }
      })
      .onProgressChange((event) => {
        if (event !== undefined) {
          nativeApi.onOhosWebProgress(this.args.instanceId, event.newProgress);
        }
      })
      .onTitleReceive((event) => {
        if (event !== undefined) {
          nativeApi.onOhosWebTitle(this.args.instanceId, event.title);
        }
      })
      .onPageEnd(() => {
        this.injectBridgeScript();
      })
      .onSslErrorEventReceive((event) => {
        if (event !== undefined) {
          const sslErrorId: string = saveSslHandler(this.args.instanceId, event.handler);
          nativeApi.onOhosWebSslError(this.args.instanceId, this.currentUrl(), sslErrorId);
        }
      })
  }
}
