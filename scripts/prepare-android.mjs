import fs from 'node:fs';
import path from 'node:path';

const root = process.cwd();
const android = path.join(root, 'android');
if (!fs.existsSync(android)) throw new Error('ابتدا دستور npx cap add android را اجرا کنید.');
const javaDir = path.join(android, 'app/src/main/java/org/example/dastan');
fs.mkdirSync(javaDir, { recursive: true });
for (const name of ['DastanNativePlugin.java', 'DastanPlaybackService.java']) {
  fs.copyFileSync(path.join(root, 'native', name), path.join(javaDir, name));
}

const mainActivity = path.join(javaDir, 'MainActivity.java');
fs.writeFileSync(mainActivity, `package org.example.dastan;\n\nimport android.os.Bundle;\nimport com.getcapacitor.BridgeActivity;\n\npublic class MainActivity extends BridgeActivity {\n  @Override\n  public void onCreate(Bundle savedInstanceState) {\n    registerPlugin(DastanNativePlugin.class);\n    super.onCreate(savedInstanceState);\n  }\n}\n`, 'utf8');

const gradlePath = path.join(android, 'app/build.gradle');
let gradle = fs.readFileSync(gradlePath, 'utf8');
const dependencies = [
  '    implementation "androidx.documentfile:documentfile:1.0.1"',
  '    implementation "androidx.media3:media3-exoplayer:1.5.1"',
  '    implementation "androidx.media3:media3-session:1.5.1"',
  '    implementation "androidx.core:core:1.15.0"'
].join('\n');
if (!gradle.includes('androidx.media3:media3-exoplayer')) {
  gradle = gradle.replace(/dependencies\s*\{/, match => `${match}\n${dependencies}`);
}
fs.writeFileSync(gradlePath, gradle, 'utf8');

const manifestPath = path.join(android, 'app/src/main/AndroidManifest.xml');
let manifest = fs.readFileSync(manifestPath, 'utf8');
if (!manifest.includes('FOREGROUND_SERVICE_MEDIA_PLAYBACK')) {
  manifest = manifest.replace('<application', '    <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />\n    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK" />\n\n    <application');
}
if (!manifest.includes('DastanPlaybackService')) {
  manifest = manifest.replace('</application>', `        <service\n            android:name="org.example.dastan.DastanPlaybackService"\n            android:exported="true"\n            android:foregroundServiceType="mediaPlayback">\n            <intent-filter>\n                <action android:name="androidx.media3.session.MediaSessionService" />\n            </intent-filter>\n        </service>\n    </application>`);
}
fs.writeFileSync(manifestPath, manifest, 'utf8');
console.log('Android native files and permissions installed.');
