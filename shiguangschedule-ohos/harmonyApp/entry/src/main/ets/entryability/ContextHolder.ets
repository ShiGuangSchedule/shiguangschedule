import { Context } from '@kit.AbilityKit';
import { UIContext } from '@kit.ArkUI';

/** 应用级 Context 的全局持有者，供非 UI 组件中的桥接模块使用。 */
export class AppContextHolder {
  private static context: Context | undefined = undefined;

  static set(context: Context): void {
    AppContextHolder.context = context;
  }

  static get(): Context | undefined {
    return AppContextHolder.context;
  }

  static clear(): void {
    AppContextHolder.context = undefined;
  }
}

/** 主窗口 UIContext 的全局持有者，供非 UI 组件中的弹窗与界面操作使用。 */
export class UiContextHolder {
  private static uiContext: UIContext | undefined = undefined;

  static set(context: UIContext): void {
    UiContextHolder.uiContext = context;
  }

  static get(): UIContext | undefined {
    return UiContextHolder.uiContext;
  }

  static clear(): void {
    UiContextHolder.uiContext = undefined;
  }
}
