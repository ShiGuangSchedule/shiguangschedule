import { AbilityConstant, ConfigurationConstant, UIAbility, Want } from '@kit.AbilityKit';
import { BusinessError } from '@kit.BasicServicesKit';
import { fileIo, fileUri } from '@kit.CoreFileKit';
import { systemShare } from '@kit.ShareKit';
import { hilog } from '@kit.PerformanceAnalysisKit';
import { window } from '@kit.ArkUI';
import { webview } from '@kit.ArkWeb';
import { AppContextHolder, UiContextHolder } from './ContextHolder';
import nativeApi from 'libentry.so';

const DOMAIN = 0x0000;

/** 解析导入文件名。 */
function resolveFileName(uriName: string, suggestedName?: string): string {
  if (uriName.length > 0 && uriName.toLowerCase().endsWith('.json')) {
    return uriName;
  }
  if (suggestedName !== undefined && suggestedName.toLowerCase().endsWith('.json')) {
    return suggestedName;
  }
  return uriName.length > 0 ? uriName : 'import.json';
}

export default class EntryAbility extends UIAbility {
  onCreate(want: Want, _launchParam: AbilityConstant.LaunchParam): void {
    AppContextHolder.set(this.context);
    try {
      webview.WebviewController.initializeWebEngine();
    } catch (err) {
    }
    try {
      nativeApi.initRuntime(this.context);
    } catch (err) {
      hilog.error(DOMAIN, 'testTag', 'Failed to init runtime. Cause: %{public}s', JSON.stringify(err));
    }
    try {
      this.context.getApplicationContext().setColorMode(ConfigurationConstant.ColorMode.COLOR_MODE_NOT_SET);
    } catch (err) {
      hilog.error(DOMAIN, 'testTag', 'Failed to set colorMode. Cause: %{public}s', JSON.stringify(err));
    }
    hilog.info(DOMAIN, 'testTag', '%{public}s', 'Ability onCreate');

    this.handleIncomingWant(want);
  }

  onNewWant(want: Want): void {
    this.handleIncomingWant(want);
  }

  /** 处理外部文件 Want。 */
  private handleIncomingWant(want: Want): void {
    const action: string | undefined = want.action;
    if (action === 'ohos.want.action.viewData') {
      const uri: string | undefined = want.uri;
      if (uri !== undefined && uri.length > 0) {
        this.deliverFileFromUri(uri);
      }
    } else if (action === 'ohos.want.action.sendData') {
      systemShare.getSharedData(want)
        .then((data: systemShare.SharedData) => {
          for (const record of data.getRecords()) {
            const uri: string | undefined = record.uri;
            if (uri !== undefined && uri.length > 0) {
              this.deliverFileFromUri(uri, record.title);
            }
          }
        })
        .catch((error: BusinessError) => {
          hilog.error(DOMAIN, 'testTag', 'Failed to getSharedData. Code: %{public}d, message: %{public}s',
            error.code, error.message);
        });
    }
  }

  /** 读取并投递外部文件。 */
  private deliverFileFromUri(uri: string, suggestedName?: string): void {
    try {
      const uriObject: fileUri.FileUri = new fileUri.FileUri(uri);
      const fileName: string = resolveFileName(uriObject.name, suggestedName);
      if (!fileName.toLowerCase().endsWith('.json')) {
        return;
      }
      const content: string = fileIo.readTextSync(uriObject.path);
      nativeApi.onOhosExternalFileReceived(fileName, content);
    } catch (error) {
      hilog.error(DOMAIN, 'testTag', 'Failed to receive external file. Cause: %{public}s', JSON.stringify(error));
    }
  }

  onDestroy(): void {
    AppContextHolder.clear();
    hilog.info(DOMAIN, 'testTag', '%{public}s', 'Ability onDestroy');
  }

  onWindowStageCreate(windowStage: window.WindowStage): void {
    hilog.info(DOMAIN, 'testTag', '%{public}s', 'Ability onWindowStageCreate');

    try {
      const mainWindow = windowStage.getMainWindowSync();

      windowStage.loadContent('pages/Index', (err) => {
        if (err.code) {
          hilog.error(DOMAIN, 'testTag', 'Failed to load the content. Cause: %{public}s', JSON.stringify(err));
          return;
        }
        hilog.info(DOMAIN, 'testTag', 'Succeeded in loading the content.');
        try {
          // 保存主窗口的 UIContext，供全局桥接模块使用
          const uiContext = mainWindow.getUIContext();
          if (uiContext !== undefined && uiContext.isAvailable()) {
            UiContextHolder.set(uiContext);
            hilog.info(DOMAIN, 'testTag', 'UIContext bound to UiContextHolder');
          } else {
            hilog.error(DOMAIN, 'testTag', 'UIContext is unavailable');
          }
        } catch (error) {
          hilog.error(DOMAIN, 'testTag', 'Failed to bind UIContext. Cause: %{public}s', JSON.stringify(error));
        }
      });
    } catch (error) {
      hilog.error(DOMAIN, 'testTag', 'Failed to create window stage. Cause: %{public}s', JSON.stringify(error));
    }
  }

  onWindowStageDestroy(): void {
    UiContextHolder.clear();
    hilog.info(DOMAIN, 'testTag', '%{public}s', 'Ability onWindowStageDestroy');
  }

  onForeground(): void {
    hilog.info(DOMAIN, 'testTag', '%{public}s', 'Ability onForeground');
  }

  onBackground(): void {
    hilog.info(DOMAIN, 'testTag', '%{public}s', 'Ability onBackground');
  }
}
