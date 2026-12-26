import { ExportFunction } from '@cpf-kmp-cmp/arkts-annotation';
import { picker, fileIo as fs, fileUri, WriteOptions, WatchEvent } from '@kit.CoreFileKit';
import { photoAccessHelper } from '@kit.MediaLibraryKit';
import { AppStorageV2 } from '@kit.ArkUI';
import { systemShare } from '@kit.ShareKit';
import { common } from '@kit.AbilityKit';
import { BridgeContext } from '../entryability/BridgeContext';

const CLOSE_WRITE = 0x8;
const watchers = new Map<string, fs.Watcher>();

function getContext(): common.UIAbilityContext {
  const bridge: BridgeContext | undefined = AppStorageV2.connect(BridgeContext, 'bridgeContext');
  if (bridge === undefined || bridge === null) {
    throw new Error('BridgeContext is not initialized');
  }
  return bridge.context as common.UIAbilityContext;
}

function fileNameFromUri(uri: string): string {
  const cleaned: string = uri.split('?')[0];
  const index: number = cleaned.lastIndexOf('/');
  const name: string = index >= 0 ? cleaned.substring(index + 1) : '';
  return name.length > 0 ? name : `import-${Date.now()}`;
}

function ensureDir(dir: string): void {
  try {
    if (!fs.accessSync(dir)) {
      fs.mkdirSync(dir, true);
    }
  } catch (error) {
    throw new Error(`ensureDir failed: ${JSON.stringify(error)}`);
  }
}

async function copyIntoSandbox(sourceUri: string): Promise<string> {
  let source: fs.File | undefined = undefined;
  try {
    const dir: string = `${getContext().cacheDir}/imports`;
    ensureDir(dir);
    source = fs.openSync(sourceUri, fs.OpenMode.READ_ONLY);
    const fileName: string = fileNameFromUri(sourceUri);
    let targetPath: string = `${dir}/${fileName}`;
    if (fs.accessSync(targetPath)) {
      targetPath = `${dir}/${Date.now()}-${fileName}`;
    }
    await fs.copyFile(source.fd, targetPath);
    return targetPath;
  } catch (error) {
    throw new Error(`copyIntoSandbox failed: ${JSON.stringify(error)}`);
  } finally {
    if (source !== undefined) {
      try {
        fs.closeSync(source);
      } catch (closeError) {
      }
    }
  }
}

@ExportFunction()
export async function pickDocuments(
  multiple: boolean,
  maxItems: number,
  fileSuffixFilters: string[],
): Promise<string[]> {
  try {
    const context: common.UIAbilityContext = getContext();
    const limit: number = multiple ? (maxItems > 0 ? maxItems : 50) : 1;
    let uris: string[] = [];

    // 当前业务中文件导入（json/zip）均经 FileKitType.File 传入后缀，
    // 仅图片选择使用 FileKitType.Image，在 OHOS 侧被转换为空后缀列表，
    // 因此以空列表分流到图库选择器。
    // 临时约定：待 FileKit 透传 FileKitType 后改为按类型分流。
    if (fileSuffixFilters.length === 0) {
      const options: photoAccessHelper.PhotoSelectOptions = new photoAccessHelper.PhotoSelectOptions();
      options.MIMEType = photoAccessHelper.PhotoViewMIMETypes.IMAGE_TYPE;
      options.maxSelectNumber = limit;
      const result: photoAccessHelper.PhotoSelectResult =
        await new photoAccessHelper.PhotoViewPicker().select(options);
      uris = result.photoUris;
    } else {
      const options: picker.DocumentSelectOptions = new picker.DocumentSelectOptions();
      options.maxSelectNumber = limit;
      options.fileSuffixFilters = fileSuffixFilters;
      uris = await new picker.DocumentViewPicker(context).select(options);
    }

    if (uris.length === 0) {
      return [];
    }
    const copied: string[] = [];
    for (const uri of uris) {
      copied.push(await copyIntoSandbox(uri));
    }
    return copied;
  } catch (error) {
    throw new Error(`pickDocuments failed: ${JSON.stringify(error)}`);
  }
}

@ExportFunction()
export async function saveDocument(
  suggestedName: string,
  defaultExtension: string,
  allowedExtensions: string[],
): Promise<string | null> {
  try {
    const context: common.UIAbilityContext = getContext();
    const fileName: string = defaultExtension.length > 0 &&
      !suggestedName.endsWith(`.${defaultExtension}`)
      ? `${suggestedName}.${defaultExtension}`
      : suggestedName;

    const options: picker.DocumentSaveOptions = new picker.DocumentSaveOptions();
    options.newFileNames = [fileName];
    if (allowedExtensions.length > 0) {
      options.fileSuffixChoices = allowedExtensions.map((extension: string) => `.${extension}`);
    }

    const uris: string[] = await new picker.DocumentViewPicker(context).save(options);
    if (uris.length === 0) {
      return null;
    }
    const targetUri: string = uris[0];

    const dir: string = `${context.cacheDir}/exports`;
    ensureDir(dir);
    const tempPath: string = `${dir}/${Date.now()}-${fileName}`;
    const temp: fs.File = fs.openSync(tempPath, fs.OpenMode.CREATE | fs.OpenMode.READ_WRITE | fs.OpenMode.TRUNC);
    fs.closeSync(temp);

    let watcher: fs.Watcher | undefined = undefined;
    try {
      watcher = fs.createWatcher(tempPath, CLOSE_WRITE, (_watchEvent: WatchEvent) => {
        try {
          watcher?.stop();
          watchers.delete(tempPath);
          const source: fs.File = fs.openSync(tempPath, fs.OpenMode.READ_ONLY);
          const target: fs.File = fs.openSync(
            targetUri,
            fs.OpenMode.WRITE_ONLY | fs.OpenMode.TRUNC | fs.OpenMode.CREATE,
          );
          try {
            const buffer: ArrayBuffer = new ArrayBuffer(65536);
            let readSize: number = fs.readSync(source.fd, buffer);
            while (readSize > 0) {
              const writeOptions: WriteOptions = { offset: 0, length: readSize };
              fs.writeSync(target.fd, buffer, writeOptions);
              readSize = fs.readSync(source.fd, buffer);
            }
          } finally {
            fs.closeSync(source);
            fs.closeSync(target);
            fs.unlinkSync(tempPath);
          }
        } catch (error) {
          try {
            watcher?.stop();
            watchers.delete(tempPath);
            fs.unlinkSync(tempPath);
          } catch (cleanupError) {
          }
        }
      });
    } catch (error) {
      try {
        fs.unlinkSync(tempPath);
      } catch (cleanupError) {
      }
      throw new Error(`createWatcher failed: ${JSON.stringify(error)}`);
    }
    watchers.set(tempPath, watcher);
    watcher.start();
    return tempPath;
  } catch (error) {
    throw new Error(`saveDocument failed: ${JSON.stringify(error)}`);
  }
}

@ExportFunction()
export async function share(
  files: string[],
  mimeType: string,
  metaTitle: string,
): Promise<boolean> {
  try {
    const context: common.UIAbilityContext = getContext();
    const firstRecord: systemShare.SharedRecord = {
      utd: mimeType,
      uri: fileUri.getUriFromPath(files[0]),
      title: metaTitle,
    };
    const shareData: systemShare.SharedData = new systemShare.SharedData(firstRecord);
    for (let i = 1; i < files.length; i++) {
      const record: systemShare.SharedRecord = {
        utd: mimeType,
        uri: fileUri.getUriFromPath(files[i]),
      };
      shareData.addRecord(record);
    }
    const controller: systemShare.ShareController = new systemShare.ShareController(shareData);
    const options: systemShare.ShareControllerOptions = {
      previewMode: systemShare.SharePreviewMode.DETAIL,
      selectionMode: systemShare.SelectionMode.BATCH,
    };
    await controller.show(context, options);
    return true;
  } catch (error) {
    throw new Error(`share failed: ${JSON.stringify(error)}`);
  }
}
