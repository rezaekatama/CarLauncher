// node landmarks.js <folder> [name...]: draws the landmarks at three times their size
const {chromium} = require('playwright'), fs = require('fs'), path = require('path');
(async () => {
  const out = process.argv[2], only = process.argv.slice(3);
  const b = await chromium.launch({args: ['--use-gl=swiftshader', '--enable-webgl', '--ignore-gpu-blocklist']});
  const open = async () => { const p = await b.newPage(); await p.goto('file://' + path.join(__dirname, 'landmarks.html')); return p; };
  const first = await open(), names = (await first.evaluate(() => names)).filter(n => !only.length || only.includes(n));
  await Promise.all(names.map(async n => {
    const p = await open();
    try {
      const [d, l] = await p.evaluate(n => shoot(n, 3), n);
      for (const [s, u] of [['day', d], ['night', l]]) fs.writeFileSync(`${out}/${n}_${s}.png`, Buffer.from(u.split(',')[1], 'base64'));
    } catch (e) { console.log(String(e).slice(0, 600)); }
  }));
  await b.close();
})();
