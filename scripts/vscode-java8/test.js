const { correct } = require('./extension');
const fs = require('node:fs/promises');
const assert = require('node:assert/strict');
const test = require('node:test');

test('only generated compact entries for the Java 8 project are repaired', async t => {
    const root = await fs.mkdtemp('target/refresh-');
    t.after(() => fs.rm(root, { recursive: true }));
    const pom = await fs.readFile('pom.xml', 'utf8');
    const file = root + '/.classpath';
    const full = '<classpathentry kind="con" path="org.eclipse.jdt.launching.JRE_CONTAINER/org.eclipse.jdt.internal.debug.ui.launcher.StandardVMType/JavaSE-1.8">\r\n<attributes><attribute name="maven.pomderived" value="true"/></attributes></classpathentry>';
    const compact = full.replace('JavaSE', 'JavaSE%compact3');
    for (const [project, before, after] of [
        [pom, compact, full], [pom, full, full], [pom, compact, full],
        [pom.replace('link-manager', 'other'), compact, compact],
        [pom.replace('>8<', '>11<'), compact, compact],
        [pom, compact.replace('true', 'false'), compact.replace('true', 'false')]
    ]) {
        await fs.writeFile(root + '/pom.xml', project);
        await fs.writeFile(file, before);
        await correct(root);
        assert.equal(await fs.readFile(file, 'utf8'), after);
    }
});
