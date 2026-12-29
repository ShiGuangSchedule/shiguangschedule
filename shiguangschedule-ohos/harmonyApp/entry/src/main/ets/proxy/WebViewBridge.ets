import { ExportFunction } from '@cpf-kmp-cmp/arkts-annotation';
import { webview } from '@kit.ArkWeb';
import { BusinessError } from '@kit.BasicServicesKit';
import nativeApi from 'libentry.so';
import {
  WebViewEntry,
  getWebView,
  setPendingUrl,
  takeSslHandler,
  unregisterWebView
} from '../webview/WebViewRegistry';

/** 安全执行 controller 操作。 */
function withController(
  instanceId: string,
  action: (controller: webview.WebviewController, entry: WebViewEntry) => void
): void {
  const entry: WebViewEntry | undefined = getWebView(instanceId);
  if (entry === undefined) {
    return;
  }
  try {
    action(entry.controller, entry);
  } catch (err) {
  }
}

@ExportFunction()
export function webViewLoadUrl(instanceId: string, url: string): void {
  if (url.length === 0 || url === 'about:blank') {
    return;
  }
  if (getWebView(instanceId) === undefined) {
    setPendingUrl(instanceId, url);
    return;
  }
  const existing: WebViewEntry | undefined = getWebView(instanceId);
  if (existing !== undefined && !existing.attached) {
    // 记录待加载 URL。
    existing.loadedUrl = url;
    return;
  }
  withController(instanceId, (controller, entry) => {
    if (entry.loadedUrl !== url) {
      entry.loadedUrl = url;
      controller.loadUrl(url);
    }
  });
}

@ExportFunction()
export function webViewReload(instanceId: string): void {
  withController(instanceId, (controller) => controller.refresh());
}

@ExportFunction()
export function webViewGoBack(instanceId: string): boolean {
  const entry: WebViewEntry | undefined = getWebView(instanceId);
  if (entry === undefined) {
    return false;
  }
  try {
    if (entry.controller.accessBackward()) {
      entry.controller.backward();
      return true;
    }
  } catch (err) {
  }
  return false;
}

@ExportFunction()
export function webViewCanGoBack(instanceId: string): boolean {
  const entry: WebViewEntry | undefined = getWebView(instanceId);
  if (entry === undefined) {
    return false;
  }
  try {
    return entry.controller.accessBackward();
  } catch (err) {
    return false;
  }
}

@ExportFunction()
export function webViewGetUrl(instanceId: string): string {
  const entry: WebViewEntry | undefined = getWebView(instanceId);
  if (entry === undefined) {
    return '';
  }
  try {
    return entry.controller.getUrl() || entry.loadedUrl;
  } catch (err) {
    return entry.loadedUrl;
  }
}

@ExportFunction()
export function webViewRunJavaScript(instanceId: string, script: string, callbackId: string): void {
  withController(instanceId, (controller) => {
    controller.runJavaScript(script, (err: BusinessError, data: string) => {
      if (err) {
        nativeApi.onOhosWebJsResult(instanceId, callbackId, '', true);
      } else {
        nativeApi.onOhosWebJsResult(instanceId, callbackId, data ?? '', false);
      }
    });
  });
}

@ExportFunction()
export function webViewSetDesktopMode(
  instanceId: string,
  enabled: boolean,
  desktopUserAgent: string
): void {
  withController(instanceId, (controller, entry) => {
    if (entry.isDesktopMode === enabled) {
      return;
    }
    entry.desktopUserAgent = desktopUserAgent;
    entry.isDesktopMode = enabled;
    if (!entry.attached) {
      return;
    }
    // 先设置 UA 再重新加载当前页。
    try {
      controller.setCustomUserAgent(
        enabled ? desktopUserAgent : webview.WebviewController.getDefaultUserAgent()
      );
    } catch (err) {
    }
    const realUrl: string = controller.getUrl() || entry.loadedUrl;
    if (realUrl.length > 0 && realUrl !== 'about:blank') {
      entry.loadedUrl = realUrl;
      controller.loadUrl(realUrl);
    }
  });
}

@ExportFunction()
export function webViewSetDevTools(enabled: boolean): void {
  try {
    webview.WebviewController.setWebDebuggingAccess(enabled);
  } catch (err) {
  }
}

@ExportFunction()
export function webViewResolveSslError(sslErrorId: string, proceed: boolean): void {
  const handler: SslErrorHandler | undefined = takeSslHandler(sslErrorId);
  if (handler === undefined) {
    return;
  }
  try {
    if (proceed) {
      handler.handleConfirm();
    } else {
      handler.handleCancel();
    }
  } catch (err) {
  }
}

@ExportFunction()
export function webViewDestroy(instanceId: string): void {
  withController(instanceId, (controller) => {
    try {
      controller.stop();
    } catch (err) {
      // 忽略已销毁实例的异常。
    }
  });
  unregisterWebView(instanceId);
}
