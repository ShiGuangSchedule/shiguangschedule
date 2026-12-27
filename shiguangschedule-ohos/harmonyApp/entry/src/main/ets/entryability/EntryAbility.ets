import { AbilityConstant, ConfigurationConstant, UIAbility, Want } from '@kit.AbilityKit';
import { hilog } from '@kit.PerformanceAnalysisKit';
import { window } from '@kit.ArkUI';
import { AppContextHolder, UiContextHolder } from './ContextHolder';
import nativeApi from 'libentry.so';

const DOMAIN = 0x0000;

export default class EntryAbility extends UIAbility {
  onCreate(want: Want, launchParam: AbilityConstant.LaunchParam): void {
    AppContextHolder.set(this.context);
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
  }

  onDestroy(): void {
    AppContextHolder.clear();
    hilog.info(DOMAIN, 'testTag', '%{public}s', 'Ability onDestroy');
  }

  onWindowStageCreate(windowStage: window.WindowStage): void {
    hilog.info(DOMAIN, 'testTag', '%{public}s', 'Ability onWindowStageCreate');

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
