// Aplica ao projecto Android (criado pelo Capacitor) o código, as permissões e os ícones da AndebolCast
const fs = require('fs');
const path = require('path');
const root = path.join(__dirname, '..');
const main = path.join(root, 'android', 'app', 'src', 'main');
const res = path.join(main, 'res');

function edit(file, from, to) {
  const text = fs.readFileSync(file, 'utf8');
  const next = text.replace(from, to);
  if (next === text) throw new Error(`Não consegui alterar ${path.relative(root, file)} (${from})`);
  fs.writeFileSync(file, next);
}

// Código Java
const javaDir = path.join(main, 'java', 'com', 'filipepimentel', 'andebolcast');
fs.mkdirSync(javaDir, { recursive: true });
fs.cpSync(path.join(root, 'native', 'java'), javaDir, { recursive: true });

// Câmara e microfone
const permissions = ['CAMERA', 'RECORD_AUDIO', 'MODIFY_AUDIO_SETTINGS']
  .map((p) => `    <uses-permission android:name="android.permission.${p}" />`)
  .join('\n');
edit(path.join(main, 'AndroidManifest.xml'), '</manifest>',
  `${permissions}\n    <uses-feature android:name="android.hardware.camera" android:required="false" />\n</manifest>`);
// Para poder abrir a câmara do telemóvel e fotografar a lista de participantes (Android 11 ou superior)
edit(path.join(main, 'AndroidManifest.xml'), '</manifest>',
  '    <queries>\n        <intent>\n            <action android:name="android.media.action.IMAGE_CAPTURE" />\n' +
  '        </intent>\n    </queries>\n</manifest>');

// Ícones e ecrã de arranque
for (const dir of fs.readdirSync(res)) {
  if (dir.startsWith('drawable')) fs.rmSync(path.join(res, dir, 'splash.png'), { force: true });
}
fs.cpSync(path.join(root, 'native', 'res'), res, { recursive: true });
// Só aspeto: se o modelo do Capacitor mudar, avisa mas não impede a compilação
const styles = path.join(res, 'values', 'styles.xml');
const launch = '<item name="android:background">@drawable/splash</item>';
if (fs.readFileSync(styles, 'utf8').includes(launch)) {
  edit(styles, launch, [
    launch,
    '        <item name="windowSplashScreenBackground">#090d16</item>',
    '        <item name="windowSplashScreenAnimatedIcon">@mipmap/ic_launcher_foreground</item>'
  ].join('\n'));
} else {
  console.warn('Aviso: ecrã de arranque não alterado');
}

// Número da versão: aumenta em cada compilação, para o APK novo substituir o anterior
const gradle = path.join(root, 'android', 'app', 'build.gradle');
const build = Number(process.env.GITHUB_RUN_NUMBER || 1);
const version = require(path.join(root, 'package.json')).version.split('.')[0];
edit(gradle, /versionCode \d+/, `versionCode ${Number(version) * 1000 + build}`);
edit(gradle, /versionName "[^"]*"/, `versionName "${version}.${build}"`);
// Assinatura sempre com a mesma chave, para os APK novos atualizarem o anterior
fs.appendFileSync(gradle, `
android {
    signingConfigs {
        debug {
            storeFile file("\${rootDir}/../native/debug.keystore")
            storePassword "android"
            keyAlias "androiddebugkey"
            keyPassword "android"
        }
    }
}
`);
// Leitura de texto no telemóvel (lista de participantes), incluída no APK
fs.appendFileSync(gradle, `
dependencies {
    implementation "com.google.mlkit:text-recognition:16.0.1"
}
`);
console.log('Projecto Android preparado');
