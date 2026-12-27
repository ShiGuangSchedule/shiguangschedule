import { ExportFunction } from '@cpf-kmp-cmp/arkts-annotation';
import { common } from '@kit.AbilityKit';
import { fileIo as fs } from '@kit.CoreFileKit';
import { AppStorageV2 } from '@kit.ArkUI';
import { zlib } from '@kit.BasicServicesKit';
import { BridgeContext } from '../entryability/BridgeContext';

function getContext(): common.UIAbilityContext {
  const bridge: BridgeContext | undefined = AppStorageV2.connect(BridgeContext, 'bridgeContext');
  if (bridge === undefined || bridge === null) {
    throw new Error('BridgeContext is not initialized');
  }
  return bridge.context as common.UIAbilityContext;
}

/**
 * 将内存条目打包为 ZIP 字节数组。
 * @param names 条目名称列表
 * @param data 与 names 一一对应的条目内容
 * @return ZIP 归档字节数组
 */
@ExportFunction()
export async function packEntriesToZip(names: string[], data: Int8Array[]): Promise<Int8Array> {
  let context: common.UIAbilityContext;
  try {
    context = getContext();
  } catch (error) {
    throw new Error(`getContext failed: ${JSON.stringify(error)}`);
  }
  const workDir: string = `${context.cacheDir}/zip_work_${Date.now()}_${Math.floor(Math.random() * 1000000)}`;
  const paths: string[] = [];
  try {
    try {
      fs.mkdirSync(workDir, true);
    } catch (error) {
      throw new Error(`mkdirSync failed: ${JSON.stringify(error)}`);
    }
    for (let i = 0; i < names.length; i++) {
      const rawName: string = names[i].replace(/\\/g, '/').split('/').pop() || `entry_${i}`;
      const path: string = `${workDir}/${rawName}`;
      let file: fs.File | undefined = undefined;
      try {
        file = fs.openSync(path, fs.OpenMode.CREATE | fs.OpenMode.READ_WRITE | fs.OpenMode.TRUNC);
        const bytes: Int8Array = data[i];
        const buffer: ArrayBuffer = bytes.buffer.slice(bytes.byteOffset, bytes.byteOffset + bytes.byteLength);
        let written: number = 0;
        while (written < buffer.byteLength) {
          const n: number = fs.writeSync(file.fd, buffer.slice(written));
          if (n <= 0) {
            throw new Error(`writeSync failed for ${rawName}`);
          }
          written += n;
        }
      } catch (error) {
        throw new Error(`write entry ${rawName} failed: ${JSON.stringify(error)}`);
      } finally {
        if (file !== undefined) {
          try {
            fs.closeSync(file);
          } catch (error) {
          }
        }
      }
      paths.push(path);
    }

    const zipPath: string = `${workDir}/output.zip`;
    const options: zlib.Options = {
      level: zlib.CompressLevel.COMPRESS_LEVEL_DEFAULT_COMPRESSION,
      memLevel: zlib.MemLevel.MEM_LEVEL_DEFAULT,
      strategy: zlib.CompressStrategy.COMPRESS_STRATEGY_DEFAULT_STRATEGY,
    };
    try {
      await zlib.compressFiles(paths, zipPath, options);
    } catch (error) {
      throw new Error(`compressFiles failed: ${JSON.stringify(error)}`);
    }

    let file: fs.File | undefined = undefined;
    try {
      file = fs.openSync(zipPath, fs.OpenMode.READ_ONLY);
      const size: number = fs.statSync(zipPath).size;
      const buffer: ArrayBuffer = new ArrayBuffer(size);
      let read: number = 0;
      while (read < size) {
        const n: number = fs.readSync(file.fd, buffer.slice(read));
        if (n <= 0) {
          throw new Error('readSync failed');
        }
        read += n;
      }
      return new Int8Array(buffer);
    } catch (error) {
      throw new Error(`read zip failed: ${JSON.stringify(error)}`);
    } finally {
      if (file !== undefined) {
        try {
          fs.closeSync(file);
        } catch (error) {
        }
      }
    }
  } finally {
    for (const path of paths) {
      try {
        fs.unlinkSync(path);
      } catch (e) {
      }
    }
    try {
      fs.rmdirSync(workDir);
    } catch (e) {
    }
  }
}
