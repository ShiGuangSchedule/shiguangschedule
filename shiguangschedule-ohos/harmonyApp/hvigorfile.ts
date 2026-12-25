import { appTasks, OhosPluginId } from '@ohos/hvigor-ohos-plugin';
import type { OhosAppContext, OhosHapContext } from '@ohos/hvigor-ohos-plugin';
import { hvigor } from '@ohos/hvigor';
import type { HvigorNode, HvigorPlugin } from '@ohos/hvigor';
import { execFileSync } from 'child_process';
import * as fs from 'fs';
import * as path from 'path';

type PluginContext = {
  registerTask: (task: {
    name: string;
    run: () => void;
    postDependencies?: string[];
    dependencies?: string[];
  }) => void;
};

const CONVERTER_TASK_NAME = 'runArktsFfiConverter';
const CONVERTER_CONFIG_PARAM = 'config';
const CONVERTER_CONFIG_PATH_PARAM = 'converterConfigPath';
const CONVERTER_VERSION_PARAM = 'converterVersion';
// TODO: 正式仓库 file-storage/akinterop 目前仅提供 macOS 版 converter，
// Windows 二进制暂用 file-storage-inner/akinterop 4.0.0-01/02；
// 正式仓库补齐各平台二进制后改回：
// https://maven.eazytec-cloud.com/nexus/repository/file-storage/akinterop
const CONVERTER_REPO_ROOT = 'https://maven.eazytec-cloud.com/nexus/repository/file-storage-inner/akinterop';
const CONVERTER_CACHE_RELATIVE_DIR = path.join('.hvigor', 'cache', 'akinterop', 'arkts-ffi-converter');
const CONVERTER_FILE_NAME = 'arkts-ffi-converter';
// 默认参数：直接运行 hvigorw.bat runArktsFfiConverter 即可，命令行 -p 参数仍可覆盖
const DEFAULT_CONVERTER_VERSION = '4.0.0-02';
const DEFAULT_CONVERTER_CONFIG = 'config.json';

function remoteConverterFileName(): string {
  if (process.platform === 'darwin' && process.arch === 'arm64') {
    return `${CONVERTER_FILE_NAME}-darwin-arm64`;
  }
  if (process.platform === 'linux' && process.arch === 'x64') {
    return `${CONVERTER_FILE_NAME}-linux-x64`;
  }
  if (process.platform === 'win32' && process.arch === 'x64') {
    return `${CONVERTER_FILE_NAME}-windows-x64.exe`;
  }
  throw new Error(
    `[akinterop] unsupported converter host: ${process.platform}/${process.arch}. ` +
      'Supported: darwin/arm64, linux/x64, win32/x64.',
  );
}

function resolveLocalConverterBinary(appDir: string): string | null {
  const fileName = process.platform === 'win32' ? `${CONVERTER_FILE_NAME}.exe` : CONVERTER_FILE_NAME;
  const relativePath = path.join('..', 'arkts-ffi-converter', 'dist', fileName);
  const localConverterBin = path.resolve(appDir, relativePath);
  if (fs.existsSync(localConverterBin)) {
    console.log(`[akinterop] using local converter: ${localConverterBin}`);
    return localConverterBin;
  }
  return null;
}

function ensureRemoteConverterBinary(appDir: string, version: string): string {
  const fileName = remoteConverterFileName();
  const cacheDir = path.join(appDir, CONVERTER_CACHE_RELATIVE_DIR, version);
  const converterBin = path.join(cacheDir, fileName);
  const downloadUrl = `${CONVERTER_REPO_ROOT}/${version}/${fileName}`;
  if (fs.existsSync(converterBin)) {
    console.log(`[akinterop] using cached converter version=${version} file=${fileName}`);
    return converterBin;
  }

  fs.mkdirSync(cacheDir, { recursive: true });
  console.log(`[akinterop] downloading converter version=${version} from: ${downloadUrl}`);
  const tmpPath = `${converterBin}.tmp`;
  let completed = false;
  const download = (url: string) => execFileSync(
    'curl', ['-L', '--fail', '--silent', '--show-error', '--write-out', '%{http_code}', url, '-o', tmpPath],
    { stdio: ['ignore', 'pipe', 'pipe'] },
  );
  try {
    if (fs.existsSync(tmpPath)) {
      fs.rmSync(tmpPath, { force: true });
    }
    try {
      download(downloadUrl);
    } catch (error) {
      if (process.platform !== 'darwin' ||
          (error as { stdout?: Buffer }).stdout?.toString() !== '404') {
        throw error;
      }
      download(`${CONVERTER_REPO_ROOT}/${version}/${CONVERTER_FILE_NAME}`);
    }
    fs.renameSync(tmpPath, converterBin);
    completed = true;
  } finally {
    if (fs.existsSync(tmpPath)) {
      try {
        fs.rmSync(tmpPath, { force: true });
      } catch (_ignored) {
        // best effort tmp cleanup
      }
    }
    if (!completed) {
      if (fs.existsSync(converterBin)) {
        try {
          fs.rmSync(converterBin, { force: true });
        } catch (_ignored) {
          // best effort broken cache cleanup
        }
      }
    }
  }
  return converterBin;
}

function runConverterPlugin() {
  return {
    pluginId: 'akinterop.converter.manual-task',
    apply(pluginContext: PluginContext) {
      pluginContext.registerTask({
        name: CONVERTER_TASK_NAME,
        run: () => {
          const hvigorRuntime = hvigor;
          const versionParam = hvigorRuntime.getParameter().getExtParam(CONVERTER_VERSION_PARAM) as string | undefined;
          const requestedVersion = (versionParam == null ? '' : String(versionParam).trim()) || DEFAULT_CONVERTER_VERSION;
          const hasRequestedVersion = requestedVersion.length > 0;

          const appDir = process.cwd();
          const converterBin = hasRequestedVersion
            ? ensureRemoteConverterBinary(appDir, requestedVersion)
            : resolveLocalConverterBinary(appDir);
          if (!converterBin) {
            throw new Error(`[akinterop] local converter not found, please specify '${CONVERTER_VERSION_PARAM}' to download from remote`);
          }
          if (!fs.existsSync(converterBin)) {
            throw new Error(`[akinterop] converter binary not found: ${converterBin}`);
          }

          const configPathParam =
            (hvigorRuntime.getParameter().getExtParam(CONVERTER_CONFIG_PATH_PARAM) as string | undefined) ??
            (hvigorRuntime.getParameter().getExtParam(CONVERTER_CONFIG_PARAM) as string | undefined);
          const configPath = !configPathParam || !String(configPathParam).trim()
            ? path.join(appDir, DEFAULT_CONVERTER_CONFIG)
            : path.isAbsolute(configPathParam)
              ? configPathParam
              : path.resolve(appDir, configPathParam);
          if (!fs.existsSync(configPath)) {
            throw new Error(`[akinterop] converter config not found: ${configPath}`);
          }

          try {
            fs.chmodSync(converterBin, 0o755);
          } catch (_ignored) {
            // best effort chmod
          }

          execFileSync(converterBin, ['--config', configPath], {
            cwd: appDir,
            stdio: 'inherit'
          });
        }
      });
    }
  };
}

function dynamicHapNamePlugin(): HvigorPlugin {
  return {
    pluginId: 'shiguangschedule.dynamic-hap-name',
    apply(currentNode: HvigorNode): void {
      const appContext = currentNode.getContext(OhosPluginId.OHOS_APP_PLUGIN) as OhosAppContext;
      const versionName = appContext.getAppJsonOpt().app.versionName;
      const buildMode = appContext.getBuildMode();

      const buildProfileOpt = appContext.getBuildProfileOpt();
      for (const product of buildProfileOpt.app.products ?? []) {
        product.output = {
          ...(product.output ?? {}),
          artifactName: `shiguangschedule-v${versionName}-ohos-${buildMode}`
        };
      }
      appContext.setBuildProfileOpt(buildProfileOpt);

      hvigor.nodesEvaluated(() => {
        currentNode.subNodes((node: HvigorNode) => {
          const hapContext = node.getContext(OhosPluginId.OHOS_HAP_PLUGIN) as OhosHapContext | undefined;
          if (!hapContext) return;
          const hapBuildProfileOpt = hapContext.getBuildProfileOpt();
          for (const target of hapBuildProfileOpt.targets ?? []) {
            const abi = target.name === 'default' ? 'universal' : target.name;
            target.output = {
              ...(target.output ?? {}),
              artifactName: `shiguangschedule-v${versionName}-ohos-${abi}-${buildMode}`
            };
          }
          hapContext.setBuildProfileOpt(hapBuildProfileOpt);
        });
      });
    }
  };
}

export default {
  system: appTasks, /* Built-in plugin of Hvigor. It cannot be modified. */
  plugins: [runConverterPlugin(), dynamicHapNamePlugin()] /* Custom plugin to extend the functionality of Hvigor. */
}
