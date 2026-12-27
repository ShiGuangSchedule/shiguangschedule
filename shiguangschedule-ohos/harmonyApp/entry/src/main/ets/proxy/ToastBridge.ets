import { ExportFunction } from '@cpf-kmp-cmp/arkts-annotation';
import { BusinessError } from '@kit.BasicServicesKit';
import { hilog } from '@kit.PerformanceAnalysisKit';
import { UiContextHolder } from '../entryability/ContextHolder';

const DOMAIN = 0x0000;
const TAG = 'ToastBridge';

/**
 * 显示系统即时反馈（Toast）。
 * @param message 提示内容
 */
@ExportFunction()
export function showToast(message: string): void {
  hilog.info(DOMAIN, TAG, 'showToast called, message=%{public}s', message);
  try {
    const uiContext = UiContextHolder.get();
    if (uiContext === undefined || !uiContext.isAvailable()) {
      hilog.error(DOMAIN, TAG, 'uiContext is unavailable');
      return;
    }
    hilog.info(DOMAIN, TAG, 'uiContext ready, calling openToast');
    uiContext.getPromptAction()
      .openToast({ message: message, duration: 2000 })
      .then((toastId: number) => {
        hilog.info(DOMAIN, TAG, 'openToast success, id=%{public}d', toastId);
      })
      .catch((error: BusinessError) => {
        hilog.error(DOMAIN, TAG, 'openToast failed, code=%{public}d, message=%{public}s', error.code, error.message);
      });
  } catch (error) {
    hilog.error(DOMAIN, TAG, 'showToast exception: %{public}s', JSON.stringify(error));
  }
}
