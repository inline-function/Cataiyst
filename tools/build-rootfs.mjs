// Builds the Linux userland the app will unpack into its own private dir.
//
// Termux ships prebuilt aarch64 debs whose tree is laid out at the absolute prefix the binaries
// were compiled against (`/data/data/com.termux/files/usr/...`), so the payload is kept at that
// path inside our archive and proot makes it resolvable at run time. The merge happens on the tar
// stream rather than on disk: Windows extraction turns the packages' symlinks into junk files.
import { execFileSync } from 'node:child_process';
import fs from 'node:fs';
import path from 'node:path';
import zlib from 'node:zlib';

const REPO = 'https://packages.termux.dev/apt/termux-main/';
const ROOT = 'tmpshots/rootfs';
const INDEX = 'tmpshots/termux_Packages';
const TAR = 'C:/Windows/System32/tar.exe';
const XZ = 'E:/Git/mingw64/bin/xz.exe';

const SEED = [
  'bash', 'coreutils', 'grep', 'sed', 'gawk', 'findutils', 'tar', 'gzip', 'bzip2', 'xz-utils',
  'zip', 'unzip', 'diffutils', 'which', 'less', 'curl', 'git', 'ca-certificates', 'proot',
  'util-linux', 'procps', 'python',
];
// Termux's own integration glue: it drags in dialog, termux-am and friends for features that only
// mean something inside the Termux app.
const PRUNE = new Set(['termux-tools', 'termux-am', 'termux-am-socket', 'termux-auth', 'termux-core', 'termux-exec', 'dialog']);

const cstr = (b, o, n) => b.toString('latin1', o, o + n).split('\0')[0];
const oct = (b, o, n) => cstr(b, o, n).trim();
const octal = (value, digits) => value.toString(8).padStart(digits - 1, '0') + '\0';

fs.mkdirSync(ROOT, { recursive: true });
if (!fs.existsSync(INDEX)) {
  execFileSync('curl', ['-s', '-o', INDEX, REPO + 'dists/stable/main/binary-aarch64/Packages'], { stdio: 'inherit' });
}

const pkgs = new Map();
for (const block of fs.readFileSync(INDEX, 'utf8').split('\n\n')) {
  const field = (k) => (block.match(new RegExp('^' + k + ': (.*)$', 'm')) || [, ''])[1].trim();
  const name = field('Package');
  if (name) {
    pkgs.set(name, {
      name,
      version: field('Version'),
      filename: field('Filename'),
      size: Number(field('Size') || 0),
      installed: Number(field('Installed-Size') || 0),
      deps: field('Depends').split(',').map((d) => d.trim().split(/\s+/)[0]).filter(Boolean),
    });
  }
}

const wanted = new Map();
{
  const queue = [...SEED];
  while (queue.length) {
    const name = queue.shift();
    if (PRUNE.has(name) || wanted.has(name)) continue;
    const p = pkgs.get(name);
    if (!p) throw new Error('not in repo: ' + name);
    wanted.set(name, p);
    queue.push(...p.deps);
  }
}

const debDir = path.join(ROOT, 'debs');
fs.mkdirSync(debDir, { recursive: true });
const entries = new Map();
let download = 0;

for (const p of wanted.values()) {
  const deb = path.join(debDir, path.basename(p.filename));
  if (!fs.existsSync(deb) || fs.statSync(deb).size !== p.size) {
    execFileSync('curl', ['-s', '--fail', '-o', deb, REPO + p.filename], { stdio: 'inherit' });
  }
  download += fs.statSync(deb).size;

  const work = path.join(ROOT, 'work');
  fs.rmSync(work, { recursive: true, force: true });
  fs.mkdirSync(work, { recursive: true });
  const listed = execFileSync(TAR, ['-tf', deb], { encoding: 'utf8' }).split(/\r?\n/);
  const member = ['data.tar.xz', 'data.tar.gz', 'data.tar'].find((m) => listed.includes(m));
  if (!member) throw new Error('no data.tar member in ' + deb);
  execFileSync(TAR, ['-xf', deb, '-C', work, member], { stdio: 'inherit' });
  const packed = path.join(work, member);
  const plain = path.join(work, 'data.tar');
  if (member.endsWith('.xz')) {
    const fd = fs.openSync(plain, 'w');
    try {
      execFileSync(XZ, ['-dc', packed], { stdio: ['ignore', fd, 'inherit'] });
    } finally {
      fs.closeSync(fd);
    }
  } else if (member.endsWith('.gz')) {
    fs.writeFileSync(plain, zlib.gunzipSync(fs.readFileSync(packed)));
  } else {
    fs.copyFileSync(packed, plain);
  }
  mergeTar(plain, entries);
  console.log('  merged ' + p.name.padEnd(16) + p.version);
}

// The Python language server is pure-Python wheels installed on the host. It rides in the same
// archive as the interpreter so the first Python project needs no network and no pip.
const PYLSP = path.join(ROOT, 'extras', 'pylsp');
if (fs.existsSync(PYLSP)) {
  mergeDir(PYLSP, 'data/data/com.termux/files/usr/lib/cataiyst/pylsp', entries);
}

const out = path.resolve('app/src/main/assets/linux.tar');
fs.mkdirSync(path.dirname(out), { recursive: true });
writeTar(out, entries);
fs.rmSync(path.join(ROOT, 'work'), { recursive: true, force: true });

const bytes = fs.statSync(out).size;
let files = 0;
let links = 0;
let dirs = 0;
for (const e of entries.values()) {
  if (e.type === '2') links++;
  else if (e.type === '5') dirs++;
  else files++;
}
console.log(
  `\npackages=${wanted.size} download=${(download / 1048576).toFixed(1)} MiB` +
    ` entries=${entries.size} (files=${files} links=${links} dirs=${dirs})` +
    `\n${out} = ${(bytes / 1048576).toFixed(1)} MiB`,
);

/** Copy every member of one package's data.tar into the shared entry map; first package wins. */
function mergeTar(tarPath, into) {
  const buf = fs.readFileSync(tarPath);
  let off = 0;
  let longName = null;
  while (off + 512 <= buf.length) {
    const header = buf.subarray(off, off + 512);
    if (header[0] === 0) break;
    const rawName = cstr(header, 0, 100).replace(/^\.\//, '');
    const prefix = cstr(header, 345, 155);
    const size = Number.parseInt(oct(header, 124, 12) || '0', 8);
    const type = String.fromCharCode(header[156]);
    const data = buf.subarray(off + 512, off + 512 + size);
    off += 512 + Math.ceil(size / 512) * 512;
    // GNU archives spell long names with a separate entry that the next header is supposed to read.
    if (type === 'L') {
      longName = data.toString('latin1').split('\0')[0];
      continue;
    }
    if (type === '7' || type === 'x' || type === 'g' || type === 'K') continue;
    const name = longName ?? (prefix ? prefix + '/' + rawName : rawName);
    longName = null;
    if (!name || into.has(name)) continue;
    into.set(name, {
      name,
      type,
      mode: Number.parseInt(oct(header, 100, 8), 8) & 0o7777,
      link: type === '2' ? cstr(header, 157, 100) : '',
      data: type === '2' ? Buffer.from(cstr(header, 157, 100), 'latin1') : data,
    });
  }
}

/** Copy a host directory into the tar map under [prefix], preserving plain files and directories. */
function mergeDir(dir, prefix, into) {
  for (const name of fs.readdirSync(dir)) {
    const full = path.join(dir, name);
    const stat = fs.statSync(full);
    const entryName = prefix + '/' + name;
    if (stat.isDirectory()) {
      if (!into.has(entryName)) {
        into.set(entryName, { name: entryName, type: '5', mode: 0o755, link: '', data: Buffer.alloc(0) });
      }
      mergeDir(full, entryName, into);
    } else if (stat.isFile() && !into.has(entryName)) {
      into.set(entryName, { name: entryName, type: '0', mode: 0o644, link: '', data: fs.readFileSync(full) });
    }
  }
}

function writeTar(target, map) {
  const chunks = [];
  for (const e of [...map.values()].sort((a, b) => a.name.localeCompare(b.name))) {
    const link = e.type === '2';
    const body = link ? Buffer.alloc(0) : e.data;
    // ustar's name field is 100 bytes. The Python stdlib has modules whose full path is longer
    // than that (`lib/python3.14/lib-dynload/binascii…so`), and truncating the name silently
    // produced a tree Python could not import from. GNU's long-name record carries the real path.
    if (e.name.length > 99) {
      const long = Buffer.from(e.name + '\0', 'latin1');
      const longPad = (512 - (long.length % 512)) % 512;
      const header = Buffer.alloc(512);
      header.write('././@LongLink', 0, 'latin1');
      header.write(octal(0o644, 7), 100, 'latin1');
      header.write(octal(0, 7), 108, 'latin1');
      header.write(octal(0, 7), 116, 'latin1');
      header.write(octal(long.length, 11), 124, 'latin1');
      header.write(octal(0, 7), 136, 'latin1');
      header[156] = 'L'.charCodeAt(0);
      header.write('ustar  ', 257, 'latin1');
      header.fill(0x20, 148, 156);
      let sum = 0;
      for (const b of header) sum += b;
      header.write(sum.toString(8).padStart(6, '0') + '\0 ', 148, 'latin1');
      chunks.push(header, long, Buffer.alloc(longPad));
    }
    const header = Buffer.alloc(512);
    header.write(e.name.slice(0, 99), 0, 'latin1');
    header.write(octal(e.mode, 7), 100, 'latin1');
    header.write(octal(0, 7), 108, 'latin1');
    header.write(octal(0, 7), 116, 'latin1');
    header.write(octal(body.length, 11), 124, 'latin1');
    header.write(octal(0, 7), 136, 'latin1');
    header[156] = e.type.charCodeAt(0);
    header.write('ustar  ', 257, 'latin1');
    if (link) header.write(e.link.slice(0, 99), 157, 'latin1');
    // The checksum is defined with this field read as spaces, not as the zeros it was born with.
    header.fill(0x20, 148, 156);
    let sum = 0;
    for (const b of header) sum += b;
    header.write(sum.toString(8).padStart(6, '0') + '\0 ', 148, 'latin1');
    chunks.push(header);
    if (body.length) {
      chunks.push(body);
      const pad = 512 - (body.length % 512);
      if (pad !== 512) chunks.push(Buffer.alloc(pad));
    }
  }
  chunks.push(Buffer.alloc(1024));
  fs.writeFileSync(target, Buffer.concat(chunks));
}
