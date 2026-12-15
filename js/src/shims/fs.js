// read-only `fs` over a virtual filesystem generated at build time (build.mjs, `vt:vfs`).
// It holds locale/*.json, every style.css under src/preload, and assets/icon.png,
// at the same paths they have in the upstream repo, rooted at /app.

const vfs = require('vt:vfs') //{ files: { [path]: { t: 'text' | 'b64', d: string } } }
const path = require('./path')

const files = vfs.files;
const directories = new Map() //dir -> Set of child names

for (const file of Object.keys(files)) {
    let child = file;
    let dir = path.dirname(file)

    while (true) {
        if (!directories.has(dir)) directories.set(dir, new Set())
        directories.get(dir).add(path.basename(child))

        if (dir === '/') break;
        child = dir;
        dir = path.dirname(dir)
    }
}

function error(code, syscall, p) {
    const messages = { ENOENT: 'no such file or directory', EISDIR: 'illegal operation on a directory', ENOTDIR: 'not a directory' }
    const err = new Error(`${code}: ${messages[code] || code}, ${syscall} '${p}'`)
    err.code = code;
    err.syscall = syscall;
    err.path = p;
    return err;
}

function encodingOf(options) {
    if (typeof options === 'string') return options;
    return options?.encoding ?? null;
}

function base64ToBytes(b64) {
    const binary = atob(b64)
    const bytes = new Uint8Array(binary.length)
    for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i)
    return bytes;
}

function bytesToBase64(bytes) {
    let binary = ''
    for (let i = 0; i < bytes.length; i += 0x8000) {
        binary += String.fromCharCode.apply(null, bytes.subarray(i, i + 0x8000))
    }

    return btoa(binary);
}

//just enough of Buffer for what the modules do with file contents (.toString(encoding))
class VirtualBuffer extends Uint8Array {
    toString(encoding = 'utf-8') {
        switch (String(encoding).toLowerCase()) {
            case 'base64':
                return bytesToBase64(this);
            case 'hex':
                return Array.from(this, (b) => b.toString(16).padStart(2, '0')).join('');
            case 'utf8':
            case 'utf-8':
                return new TextDecoder('utf-8').decode(this);
            default:
                throw new Error(`[vt-fs] unsupported encoding ${encoding}`);
        }
    }
}

function normalizePath(p) {
    return path.resolve(String(p));
}

function readFileSync(p, options) {
    const file = normalizePath(p)
    const entry = files[file]

    if (!entry) {
        if (directories.has(file)) throw error('EISDIR', 'read', file);
        throw error('ENOENT', 'open', file);
    }

    const encoding = encodingOf(options)
    if (entry.t === 'text') {
        if (encoding) return entry.d;
        return VirtualBuffer.from(new TextEncoder().encode(entry.d));
    }

    const bytes = VirtualBuffer.from(base64ToBytes(entry.d))
    return encoding ? bytes.toString(encoding) : bytes;
}

class Dirent {
    constructor(name, dir) {
        this.name = name;
        this.parentPath = dir;
        this.path = dir;
        this._isDir = directories.has(path.join(dir, name))
    }

    isDirectory() { return this._isDir; }
    isFile() { return !this._isDir; }
    isSymbolicLink() { return false; }
}

function readdirSync(p, options) {
    const dir = normalizePath(p)
    const children = directories.get(dir)

    if (!children) {
        if (files[dir]) throw error('ENOTDIR', 'scandir', dir);
        throw error('ENOENT', 'scandir', dir);
    }

    const names = [ ...children ].sort()
    return options?.withFileTypes ? names.map((name) => new Dirent(name, dir)) : names;
}

function existsSync(p) {
    const file = normalizePath(p)
    return !!files[file] || directories.has(file);
}

function statSync(p) {
    const file = normalizePath(p)
    const isDir = directories.has(file)

    if (!isDir && !files[file]) throw error('ENOENT', 'stat', file);

    return {
        isDirectory: () => isDir,
        isFile: () => !isDir,
        size: isDir ? 0 : readFileSync(file).length
    };
}

function unsupported(name) {
    return () => {
        throw new Error(`[vt-fs] fs.${name} is not available on Android (read-only virtual filesystem)`);
    };
}

const promises = {
    readFile: async (p, options) => readFileSync(p, options),
    readdir: async (p, options) => readdirSync(p, options),
    stat: async (p) => statSync(p),
    access: async (p) => {
        if (!existsSync(p)) throw error('ENOENT', 'access', normalizePath(p));
    }
}

module.exports = {
    readFileSync,
    readdirSync,
    existsSync,
    statSync,
    promises,
    writeFileSync: unsupported('writeFileSync'),
    mkdirSync: unsupported('mkdirSync'),
    watch: unsupported('watch')
}
