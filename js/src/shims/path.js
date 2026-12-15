// minimal posix `path` for the virtual filesystem (see fs.js)

function normalizeParts(parts, absolute) {
    const out = []
    for (const part of parts) {
        if (!part || part === '.') continue;

        if (part === '..') {
            if (out.length > 0 && out[out.length - 1] !== '..') {
                out.pop()
            } else if (!absolute) {
                out.push('..')
            }
        } else {
            out.push(part)
        }
    }

    return out;
}

function normalize(p) {
    p = String(p)
    if (p === '') return '.';

    const absolute = p.startsWith('/')
    const trailing = p.endsWith('/')
    let result = normalizeParts(p.split('/'), absolute).join('/')

    if (!result && !absolute) result = '.'
    if (result && trailing) result += '/'

    return (absolute ? '/' : '') + result;
}

function join(...parts) {
    const joined = parts.filter((p) => p !== '').map(String).join('/')
    return joined ? normalize(joined) : '.';
}

function resolve(...parts) {
    let resolved = ''
    for (let i = parts.length - 1; i >= 0 && !resolved.startsWith('/'); i--) {
        const part = String(parts[i])
        if (!part) continue;
        resolved = resolved ? `${part}/${resolved}` : part;
    }

    if (!resolved.startsWith('/')) resolved = `/${resolved}` //the virtual cwd is /

    const result = normalize(resolved)
    return result.length > 1 && result.endsWith('/') ? result.slice(0, -1) : result;
}

function dirname(p) {
    p = String(p)
    if (!p) return '.';

    const trimmed = p.length > 1 ? p.replace(/\/+$/, '') : p;
    const index = trimmed.lastIndexOf('/')
    if (index === -1) return '.';
    if (index === 0) return '/';

    return trimmed.slice(0, index);
}

function basename(p, ext) {
    let base = String(p).replace(/\/+$/, '')
    base = base.slice(base.lastIndexOf('/') + 1)

    if (ext && base.endsWith(ext) && base !== ext) base = base.slice(0, -ext.length)
    return base;
}

function extname(p) {
    const base = basename(p)
    const index = base.lastIndexOf('.')
    return index <= 0 ? '' : base.slice(index);
}

function isAbsolute(p) {
    return String(p).startsWith('/');
}

const path = {
    sep: '/',
    delimiter: ':',
    normalize,
    join,
    resolve,
    dirname,
    basename,
    extname,
    isAbsolute
}

path.posix = path;

module.exports = path;
