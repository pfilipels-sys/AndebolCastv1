// Copia a aplicação para www/ e inclui as bibliotecas no APK (sem as ir buscar à internet)
const fs = require('fs');
const path = require('path');
const root = path.join(__dirname, '..');
const www = path.join(root, 'www');

fs.rmSync(www, { recursive: true, force: true });
fs.cpSync(path.join(root, 'web'), www, { recursive: true });
fs.mkdirSync(path.join(www, 'vendor'));

let html = fs.readFileSync(path.join(www, 'index.html'), 'utf8');
const libraries = [
  ['https://unpkg.com/peerjs@1.5.4/dist/peerjs.min.js', 'peerjs/dist/peerjs.min.js', 'peerjs.min.js'],
  ['https://cdnjs.cloudflare.com/ajax/libs/qrcodejs/1.0.0/qrcode.min.js', 'qrcodejs/qrcode.min.js', 'qrcode.min.js']
];
for (const [url, source, name] of libraries) {
  if (!html.includes(url)) throw new Error('Não encontrei no index.html: ' + url);
  fs.copyFileSync(path.join(root, 'node_modules', source), path.join(www, 'vendor', name));
  html = html.replace(url, './vendor/' + name);
}
// O manifesto só serve para a versão no navegador
html = html.replace(/\s*<link rel="manifest"[^>]*>/, '');
fs.writeFileSync(path.join(www, 'index.html'), html);
console.log('www/ pronta');
