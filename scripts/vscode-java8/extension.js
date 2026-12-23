const fs = require('node:fs/promises');
const path = require('node:path');

// m2e indexes all Java 8 profiles by the same compliance level (1.8).
// Change only its generated JRE entry, preserving encoding and line endings.
async function correct(root) {
    const file = path.join(root, '.classpath');
    const original = await fs.readFile(file, 'utf8');
    const compact = /(<classpathentry\b[^>]*\bpath="org\.eclipse\.jdt\.launching\.JRE_CONTAINER\/org\.eclipse\.jdt\.internal\.debug\.ui\.launcher\.StandardVMType\/JavaSE)%compact[123](-1\.8"[^>]*>\s*<attributes>\s*<attribute name="maven\.pomderived" value="true"\s*\/>)/;
    if (!compact.test(original)) return;
    const pom = await fs.readFile(path.join(root, 'pom.xml'), 'utf8');
    if (!pom.includes('<groupId>linkmanager</groupId>') ||
        !pom.includes('<artifactId>link-manager</artifactId>') ||
        !pom.includes('<maven.compiler.release>8</maven.compiler.release>') ||
        pom.includes('compact')) return;
    if (await fs.readFile(file, 'utf8') !== original) return;
    await fs.writeFile(file, original.replace(compact, '$1$2'));
}

function activate(context) {
    const vscode = require('vscode');
    for (const folder of vscode.workspace.workspaceFolders || []) {
        if (folder.uri.scheme !== 'file') continue;
        const watcher = vscode.workspace.createFileSystemWatcher(
            new vscode.RelativePattern(folder, '.classpath'));
        let timer;
        function schedule() {
            clearTimeout(timer);
            timer = setTimeout(() => correct(folder.uri.fsPath).catch(error => {
                if (error.code !== 'ENOENT') console.error('Link Manager classpath', error);
            }), 350);
        }
        context.subscriptions.push(watcher, watcher.onDidCreate(schedule),
            watcher.onDidChange(schedule), { dispose: () => clearTimeout(timer) });
        schedule();
    }
}

module.exports = { activate, correct };
