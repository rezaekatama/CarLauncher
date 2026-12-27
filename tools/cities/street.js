// node street.js <folder> [name...]: draws what stands beside a road in the city, at three times its size
const {chromium} = require('playwright'), fs = require('fs'), path = require('path');
(async () => {
  const out = process.argv[2], only = process.argv.slice(3), b = await chromium.launch();
  const open = async () => { const p = await b.newPage(); p.on('pageerror', e => console.log(String(e))); await p.goto('file://' + path.join(__dirname, 'street.html')); return p; };
  const names = (await (await open()).evaluate(() => Object.keys(ITEMS))).filter(n => !only.length || only.includes(n));
  await Promise.all(names.map(async n => {
    const u = await (await open()).evaluate(n => shoot(n), n);
    ['day', 'night'].forEach((s, i) => fs.writeFileSync(`${out}/street_${n}_${s}.png`, Buffer.from(u[i].split(',')[1], 'base64')));
  }));
  await b.close();
})();
