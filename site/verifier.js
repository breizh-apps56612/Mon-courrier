// Essai du site dans un vrai navigateur : node site/verifier.js <adresse>
const { chromium } = require('playwright');
const assert = require('assert');

(async () => {
  const url = process.argv[2], browser = await chromium.launch(), problems = [];
  const sizes = [[1440, 900], [820, 1100], [390, 844], [360, 740]];
  await Promise.all(sizes.map(async ([width, height]) => {
    const page = await browser.newPage({ viewport: { width, height }, reducedMotion: 'reduce' }); // le défilement animé gêne les clics de l'essai
    // Une taille sur quatre interroge vraiment GitHub (60 demandes par heure) ; les autres vérifient le secours.
    if (width !== 1440) await page.route('https://api.github.com/**', (route) => route.fulfill({ status: 403, json: {} }));
    page.setDefaultTimeout(8000);
    page.on('pageerror', (e) => problems.push(`${width} : ${e}`));
    const demo = (q) => page.locator(`#demo ${q}`).first();
    const tap = async (q) => demo(q).click();
    const text = (q) => demo(q).innerText();
    const wide = async () => assert(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), 'la page déborde');

    await page.goto(`${url}?theme=casiers`);
    assert.equal(await text('h3'), '8 non lus');
    await wide();
    await tap('[data-a=menu]');
    assert.match(await text('.ai'), /6 choses t’attendent/);
    await tap('[data-a=todo]');
    assert.match(await text('.todo'), /Le jour J[^]*Le gardien des contrats[^]*Si tu as 5 minutes[^]*Rendez-vous \(2\)/);
    await tap('[data-a=keep]');
    await tap('.ai [data-a=done]');
    assert.match(await text('.todo'), /Tu peux|De quoi tout régler/);
    await tap('[data-a=menu]');
    assert.match(await text('.ai'), /4 choses t’attendent/);
    await tap('[data-a=home]');
    await tap('[data-v=BANK]');
    const tabs = await page.locator('#demo .tabs button').allInnerTexts();
    assert.deepEqual(tabs, ['Tout', 'Comptes et virements', 'Factures', 'Santé et assurance']);
    await tap('[data-a=sub][data-v=Factures]');
    await tap('[data-a=detail][data-v=Internet]');
    assert.equal(await page.locator('#demo .row').count(), 1);
    await tap('.row');
    assert.equal(await page.locator('#demo .chips button').count(), 3);
    await tap('[data-a=trash]');
    assert.equal(await page.locator('#demo .row').count(), 0);
    await tap('[data-a=undo]');
    assert.equal(await page.locator('#demo .row').count(), 1);
    await tap('[data-a=menu]');
    await tap('[data-a=look]');
    await page.waitForTimeout(700);
    assert.equal(await page.evaluate(() => document.documentElement.dataset.look), 'unparun');
    assert.equal(await text('h3'), '6 mails t’attendent');
    await wide();
    for (let i = 0; i < 6; i += 1) await tap('[data-a=seen]');
    assert.equal(await text('h3'), 'Tout est traité.');
    await page.click('#next');
    assert.equal(await page.locator('#card h3').innerText(), 'Cherche avec tes mots');

    await page.click('#net');
    assert.match(await page.locator('#out-away').innerText(), /^Pas de résumé/);
    assert.match(await page.locator('#out-here').innerText(), /^Résumé prêt/);
    await page.click('#net');
    assert.match(await page.locator('#out-away').innerText(), /^Résumé prêt/);
    await wide();

    assert.equal(await page.locator('.vs tbody tr').count(), 6);
    assert.equal(await page.locator('.apps tbody tr').count(), 5);
    for (const t of ['.vs', '.apps']) assert(await page.locator(t).evaluate((e) => [...e.querySelectorAll('tbody :is(th,td)')].every((c) => c.scrollWidth <= c.clientWidth + 1)), `${t} déborde`);

    // Les quatre autres apparences : accueil, geste propre à chacune, menu, puis la suivante.
    for (const [look, title, gesture, after] of [
      ['paysage', /Repas de famille/, '.h0', /Volt Énergie/],
      ['cadran', /Tes jours qui viennent/, '.disc[data-v="6"]', /64,20/],
      ['mosaique', /6 choses à savoir/, '.mts .mt', /Archiver/],
      ['origami', /8 non lus/, '.pleat[data-a=pleat]', /Rendez-vous chez le dentiste/],
    ]) {
      await page.goto(`${url}?theme=${look}`);
      await page.waitForTimeout(300);
      assert.match(await text('h3'), title);
      await wide();
      if (process.env.CAPTURES) await page.locator('.phone').screenshot({ path: `${process.env.CAPTURES}/${width}-${look}.png` });
      await tap(gesture);
      assert.match(await text('.scroll'), after);
      await tap('[data-a=menu]');
      assert.equal(await page.locator('#demo .folders button').count(), 6);
      if (process.env.CAPTURES) await page.locator('.phone').screenshot({ path: `${process.env.CAPTURES}/${width}-${look}-menu.png` });
      await tap('.folders button');
      await tap('[data-a=cat]');
      assert.equal(await page.locator('#demo .row').count(), 15);
      await tap('.row');
      await tap('[data-a=close]');
    }

    const info = page.locator('#apk-info');
    await info.scrollIntoViewIfNeeded();
    await page.waitForFunction(() => document.querySelector('#apk-info').textContent.startsWith('Version'), null, { timeout: 25000 });
    if (width === 1440) console.log(await info.innerText(), '|', await page.locator('#apk-new').innerText());
    await page.close();
  }));
  await browser.close();
  assert.deepEqual(problems, []);
  console.log('Site bon');
})().catch((e) => { console.error(e.message); process.exit(1); });
