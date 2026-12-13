import { inflateRawSync } from "node:zlib";

export interface ZipEntry {
  filename: string;
  content: Uint8Array;
}

const MAX_APK_BYTES = 100 * 1024 * 1024;

const CRC_TABLE = (() => {
  const table = new Uint32Array(256);
  for (let index = 0; index < 256; index += 1) {
    let value = index;
    for (let bit = 0; bit < 8; bit += 1) {
      value = value & 1 ? 0xedb88320 ^ (value >>> 1) : value >>> 1;
    }
    table[index] = value >>> 0;
  }
  return table;
})();

function crc32(bytes: Uint8Array): number {
  let value = 0xffffffff;
  for (const byte of bytes) value = CRC_TABLE[(value ^ byte) & 0xff] ^ (value >>> 8);
  return (value ^ 0xffffffff) >>> 0;
}

function dosDateTime(date: Date): { time: number; date: number } {
  const year = Math.max(1980, date.getUTCFullYear());
  return {
    time: (date.getUTCHours() << 11) | (date.getUTCMinutes() << 5) | Math.floor(date.getUTCSeconds() / 2),
    date: ((year - 1980) << 9) | ((date.getUTCMonth() + 1) << 5) | date.getUTCDate(),
  };
}

/** Builds a standards-compliant store-only ZIP for project downloads. */
export function createStoredZip(entries: ZipEntry[], now = new Date()): Buffer {
  if (entries.length > 0xffff) throw new Error("zip_too_many_entries");
  const localParts: Buffer[] = [];
  const centralParts: Buffer[] = [];
  const { time, date } = dosDateTime(now);
  let offset = 0;

  for (const entry of entries) {
    const normalizedName = entry.filename.replace(/\\/g, "/").replace(/^\/+/, "");
    if (normalizedName.split("/").some((part) => part === "..")) throw new Error("zip_path_traversal");
    const name = Buffer.from(normalizedName, "utf8");
    const data = Buffer.from(entry.content);
    const checksum = crc32(data);
    if (name.length === 0 || name.length > 0xffff || data.length > 0xffffffff || offset > 0xffffffff) {
      throw new Error("zip_entry_too_large");
    }

    const local = Buffer.alloc(30);
    local.writeUInt32LE(0x04034b50, 0);
    local.writeUInt16LE(20, 4);
    local.writeUInt16LE(0x0800, 6);
    local.writeUInt16LE(0, 8);
    local.writeUInt16LE(time, 10);
    local.writeUInt16LE(date, 12);
    local.writeUInt32LE(checksum, 14);
    local.writeUInt32LE(data.length, 18);
    local.writeUInt32LE(data.length, 22);
    local.writeUInt16LE(name.length, 26);
    local.writeUInt16LE(0, 28);
    localParts.push(local, name, data);

    const central = Buffer.alloc(46);
    central.writeUInt32LE(0x02014b50, 0);
    central.writeUInt16LE(20, 4);
    central.writeUInt16LE(20, 6);
    central.writeUInt16LE(0x0800, 8);
    central.writeUInt16LE(0, 10);
    central.writeUInt16LE(time, 12);
    central.writeUInt16LE(date, 14);
    central.writeUInt32LE(checksum, 16);
    central.writeUInt32LE(data.length, 20);
    central.writeUInt32LE(data.length, 24);
    central.writeUInt16LE(name.length, 28);
    central.writeUInt16LE(0, 30);
    central.writeUInt16LE(0, 32);
    central.writeUInt16LE(0, 34);
    central.writeUInt16LE(0, 36);
    central.writeUInt32LE(0, 38);
    central.writeUInt32LE(offset, 42);
    centralParts.push(central, name);

    offset += local.length + name.length + data.length;
  }

  const centralSize = centralParts.reduce((total, part) => total + part.length, 0);
  const end = Buffer.alloc(22);
  end.writeUInt32LE(0x06054b50, 0);
  end.writeUInt16LE(0, 4);
  end.writeUInt16LE(0, 6);
  end.writeUInt16LE(entries.length, 8);
  end.writeUInt16LE(entries.length, 10);
  end.writeUInt32LE(centralSize, 12);
  end.writeUInt32LE(offset, 16);
  end.writeUInt16LE(0, 20);
  return Buffer.concat([...localParts, ...centralParts, end]);
}

/** Reads one file from a GitHub Actions artifact ZIP without extracting to disk. */
export function findZipFileByExtension(bytes: Uint8Array, extension: string): ZipEntry | null {
  const buffer = Buffer.from(bytes);
  const end = findEndOfCentralDirectory(buffer);
  if (!end) return null;
  const totalEntries = buffer.readUInt16LE(end + 10);
  let position = buffer.readUInt32LE(end + 16);
  const wanted = extension.toLowerCase();

  for (let index = 0; index < totalEntries; index += 1) {
    if (position + 46 > buffer.length || buffer.readUInt32LE(position) !== 0x02014b50) return null;
    const method = buffer.readUInt16LE(position + 10);
    const compressedSize = buffer.readUInt32LE(position + 20);
    const uncompressedSize = buffer.readUInt32LE(position + 24);
    const nameLength = buffer.readUInt16LE(position + 28);
    const extraLength = buffer.readUInt16LE(position + 30);
    const commentLength = buffer.readUInt16LE(position + 32);
    const localOffset = buffer.readUInt32LE(position + 42);
    const filename = buffer.subarray(position + 46, position + 46 + nameLength).toString("utf8");

    if (!filename.endsWith("/") && filename.toLowerCase().endsWith(wanted)) {
      if (uncompressedSize > MAX_APK_BYTES || localOffset + 30 > buffer.length) return null;
      if (buffer.readUInt32LE(localOffset) !== 0x04034b50) return null;
      const localNameLength = buffer.readUInt16LE(localOffset + 26);
      const localExtraLength = buffer.readUInt16LE(localOffset + 28);
      const dataStart = localOffset + 30 + localNameLength + localExtraLength;
      const compressed = buffer.subarray(dataStart, dataStart + compressedSize);
      let content: Buffer;
      try {
        content = method === 0
          ? compressed
          : method === 8
            // Bound decompression so a crafted artifact cannot exhaust memory.
            ? inflateRawSync(compressed, { maxOutputLength: MAX_APK_BYTES })
            : Buffer.alloc(0);
      } catch {
        return null;
      }
      if (!content.length || content.length > MAX_APK_BYTES) return null;
      return { filename, content: new Uint8Array(content) };
    }

    position += 46 + nameLength + extraLength + commentLength;
  }
  return null;
}

function findEndOfCentralDirectory(buffer: Buffer): number | null {
  if (buffer.length < 22) return null;
  for (let position = buffer.length - 22; position >= 0; position -= 1) {
    if (buffer.readUInt32LE(position) === 0x06054b50) return position;
  }
  return null;
}
