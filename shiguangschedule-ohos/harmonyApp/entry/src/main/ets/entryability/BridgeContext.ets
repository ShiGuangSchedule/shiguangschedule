import { Context } from '@kit.AbilityKit';

/** 由 EntryAbility 注入、供 KMP 桥接模块读取的应用上下文容器。 */
export class BridgeContext {
  context: Context;

  constructor(context: Context) {
    this.context = context;
  }
}
