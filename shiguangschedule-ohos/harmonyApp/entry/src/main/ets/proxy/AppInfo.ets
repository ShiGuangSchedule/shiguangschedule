import { bundleManager } from '@kit.AbilityKit';
import { ExportFunction } from '@cpf-kmp-cmp/arkts-annotation';

@ExportFunction()
export function getAppVersionName(): string {
  const flags = bundleManager.BundleFlag.GET_BUNDLE_INFO_WITH_APPLICATION;
  return bundleManager.getBundleInfoForSelfSync(flags).versionName;
}
