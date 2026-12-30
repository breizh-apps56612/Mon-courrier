{
  const doc = document.documentElement, $ = (q) => document.querySelector(q), all = (q) => [...document.querySelectorAll(q)];
  const FEATURES = [
    { t: 'Le tri se fait tout seul', d: 'Personnes, banque, colis, services, réseaux sociaux, promos : chaque mail va dans sa catégorie, puis dans deux niveaux plus précis. Tes propres règles passent toujours avant.', x: 'Banque et factures › Factures › Énergie', i: 'grid', c: 'PEOPLE', w: 2 },
    { t: 'Cherche avec tes mots', d: 'L’appli fouille aussi le texte complet des mails.', x: '« repas de Noël »', i: 'search', c: 'BANK' },
    { t: 'Tous les fichiers', d: 'Factures, photos et documents reçus, réunis sur un seul écran.', x: 'facture-decembre.pdf', i: 'clip', c: 'PARCELS' },
    { t: 'Plus tard', d: 'Un mail disparaît et revient à l’heure que tu choisis. Tu peux aussi programmer un envoi.', x: 'Demain, 8 h', i: 'clock', c: 'SOCIAL' },
    { t: 'Les notifications utiles', d: 'Personnes, banque et colis tout de suite. Le reste attend le résumé du soir. Un code de connexion se copie d’un geste.', x: 'Résumé à 18 h', i: 'bell', c: 'PROMO' },
    { t: 'L’IA lit et te dit quoi faire', d: 'Une facture à payer, un rendez-vous, une réponse attendue : l’IA repère ce qui compte et propose les bons boutons sous le mail. Elle note tout ce qu’elle fait dans un registre.', x: 'À payer avant le 5 janvier', i: 'done', c: 'PEOPLE', w: 2 },
    { t: 'Le jour J est prêt', d: 'Un rendez-vous ou un voyage approche : l’IA retrouve l’heure, l’adresse, les papiers à prendre et le billet, puis te prévient le matin même ou la veille.', x: 'Dentiste à 14 h 30, carte Vitale', i: 'compass', c: 'PARCELS', w: 2 },
    { t: 'Le gardien des contrats', d: 'Fin d’essai gratuit, renouvellement, hausse de prix : tu es prévenu à temps, et la lettre pour résilier est prête à relire.', x: 'Essai gratuit bientôt fini', i: 'shield', c: 'PROMO' },
    { t: 'Les dossiers de ta vie', d: 'Voiture, santé, école, logement : mails et fichiers se réunissent par sujet, sans rien déplacer.', x: 'Dossier Santé', i: 'folder', c: 'BANK' },
    { t: 'Une alerte contre les arnaques', d: 'Un mail louche est signalé, avec les raisons. L’analyse se fait sur ton téléphone, et l’alerte peut se tromper.', x: 'Méfiance avec ce mail', i: 'spam', c: 'BANK', w: 2 },
    { t: 'Moins de publicités', d: 'L’appli repère les listes que tu ne lis jamais. La demande de désabonnement part seulement avec ton accord.', x: '3 listes jamais lues', i: 'close', c: 'SOCIAL', w: 2 },
    { t: 'Un ménage sans regret', d: 'L’appli propose quoi archiver et ne supprime rien sans ton accord. Ce que tu jettes attend dans « À supprimer », et tu peux tout reprendre tant que tu ne l’as pas vidé.', x: '12 promos déjà lues à archiver ?', i: 'broom', c: 'NIGHT', w: 2 },
    { t: 'Un assistant qui demande avant d’agir', d: 'Tu lui parles en français. Il sait chercher, répondre, déplacer un mail, te désabonner ou changer de thème, et attend ton accord. Écris « annule » pour défaire sa dernière action.', x: '« Montre-moi mes factures de décembre »', i: 'spark', c: 'PARCELS', w: 2 },
    { t: 'Écrire avec l’IA', d: 'Donne ton idée en quelques mots, l’IA écrit le mail. Elle peut aussi corriger, raccourcir ou adoucir ton texte, et résumer une longue conversation.', x: '« Demander un devis au plombier »', i: 'pen', c: 'SOCIAL', w: 2 },
    { t: 'Un widget sur l’écran d’accueil', d: 'Les derniers mails et le compte de chaque catégorie, sans ouvrir l’appli. Tu peux aussi choisir une mosaïque, ou « Le mot du jour » écrit par l’IA.', x: '7 non lus', i: 'inbox', c: 'PEOPLE', w: 2 },
  ];
  const state = { look: 'casiers', hue: { casiers: 'franc', unparun: 'nuit', paysage: 'plein_soleil', cadran: 'rose', mosaique: 'violette', origami: 'papiers' }, dark: matchMedia('(prefers-color-scheme: dark)').matches, card: 0 };
  const wanted = new URLSearchParams(location.search).get('theme');
  if (LOOKS.includes(wanted)) state.look = wanted;

  const palette = (look) => PALETTES.find((p) => p.look === look && p.key === state.hue[look]);
  function paint() {
    const mode = state.dark ? 'dark' : 'light', p = palette(state.look)[mode];
    // La page a deux mises en page : les blocs de Casiers, et les cartes rondes pour les cinq autres.
    doc.dataset.look = state.look === 'casiers' ? 'casiers' : 'unparun';
    doc.dataset.theme = state.look;
    doc.dataset.mode = mode;
    for (const [k, v] of Object.entries(p)) doc.style.setProperty(`--${k}`, v);
    const a = palette('casiers')[mode], b = palette('unparun')[mode];
    Object.entries({ k1: a.PEOPLE, k2: a.BANK, k3: a.PROMO, u1: b.primary, u2: b.back2, u3: b.back1, u4: state.dark ? b.onPrimary : b.accent })
      .concat(['paysage', 'cadran', 'mosaique', 'origami'].flatMap((l) => ['bg', 'ink', 'accent', 'card', 'back1', 'back2', 'PEOPLE', 'BANK', 'PARCELS', 'SERVICES', 'SOCIAL', 'S0', 'S1', 'S2', 'S3', 'S5'].map((k) => [`${l[0]}-${k}`, palette(l)[mode][k]])))
      .forEach(([k, v]) => v && doc.style.setProperty(`--${k}`, v));
    $('#look').value = state.look;
    $('meta[name=theme-color]').content = state.look === 'casiers' ? p.night : p.bg;
    all('[data-set-look]').forEach((x) => x.setAttribute('aria-pressed', x.dataset.setLook === state.look));
    const own = PALETTES.filter((x) => x.look === state.look);
    $('#hues').innerHTML = own.length < 2 ? '' : own.map((x) => {
      const c = x[mode], three = x.look === 'casiers' ? [c.PEOPLE, c.BANK, c.PROMO] : x.look === 'unparun' ? [c.bg, c.night, c.accent] : x.look === 'mosaique' ? [c.S0, c.PEOPLE, c.BANK] : x.look === 'cadran' ? [c.bg, c.PEOPLE, c.BANK] : [c.bg, c.S1, c.S5];
      return `<button type="button" data-hue="${x.key}" aria-pressed="${x.key === state.hue[state.look]}"><i>${three.map((k) => `<b style="background:${k}"></b>`).join('')}</i>${x.label}</button>`;
    }).join('');
    $('#mode').innerHTML = `${icon('moon', 20)}${state.dark ? 'Passer en clair' : 'Passer en sombre'}`;
  }
  const calm = matchMedia('(prefers-reduced-motion: reduce)');
  function change(update, from) {
    if (!document.startViewTransition || calm.matches || !from) return update();
    const r = from.getBoundingClientRect();
    doc.style.setProperty('--x', `${r.left + r.width / 2}px`);
    doc.style.setProperty('--y', `${r.top + r.height / 2}px`);
    document.startViewTransition(update);
  }
  window.setLook = (look, from = $('#demo')) => change(() => { state.look = look; paint(); Demo.setLook(look); }, from);

  // Le changement modifie la hauteur des sections : rester sur celle qu'on regarde.
  $('#look').addEventListener('change', (e) => pick(e.target.value, e.target, true));
  function pick(look, from, stay) {
    const at = all('.hero > *, main > section:not(.hero)').filter((x) => x.getBoundingClientRect().bottom > 160).sort((a, b) => a.getBoundingClientRect().top - b.getBoundingClientRect().top)[0], y = at.getBoundingClientRect().top;
    change(() => { state.look = look; paint(); Demo.setLook(look); if (stay) scrollBy({ top: at.getBoundingClientRect().top - y, behavior: 'instant' }); }, from);
  }
  document.addEventListener('click', (e) => {
    const look = e.target.closest('[data-set-look]'), hue = e.target.closest('[data-hue]');
    if (look && look.dataset.setLook !== state.look) pick(look.dataset.setLook, look);
    if (hue) { state.hue[state.look] = hue.dataset.hue; paint(); $(`[data-hue="${hue.dataset.hue}"]`).focus(); }
    if (e.target.closest('#mode')) change(() => { state.dark = !state.dark; paint(); }, $('#mode'));
    const go = e.target.closest('[data-card]');
    if (go) showCard(+go.dataset.card);
  });

  $('#rack').innerHTML = FEATURES.map((f) => `<article class="${f.w ? 'wide' : ''}" style="background:var(--${f.c === 'NIGHT' ? 'night' : f.c});color:var(--${f.c === 'NIGHT' ? 'onNight' : `${f.c}t`})">${icon(f.i, 44)}<h3>${f.t}</h3><p>${f.d}</p><p class="x">${f.x}</p></article>`).join('');
  function showCard(n) {
    state.card = n;
    const f = FEATURES[n], next = (n + 1) % FEATURES.length;
    $('#card').innerHTML = `<mark>${f.x}</mark><h3>${f.t}</h3><p>${f.d}</p>`;
    $('#next').dataset.card = next;
    $('#next span').textContent = next ? 'C’est vu, au suivant' : 'Revenir au début';
    all('#list button').forEach((b, i) => b.setAttribute('aria-pressed', i === n));
  }
  $('.deck').insertAdjacentHTML('beforeend', `<button type="button" class="btn" id="next" data-card="1"><span></span>${icon('next', 20)}</button>`);
  $('#list').innerHTML = FEATURES.map((f, i) => `<li><button type="button" data-card="${i}">${icon(f.i, 24)}${f.t}</button></li>`).join('');
  showCard(0);

  // Le même mail, résumé sur place ou par une IA en ligne, avec et sans Internet.
  function compare(cut) {
    const ia = $('#ia');
    ia.classList.toggle('cut', cut);
    $('#net').textContent = cut ? 'Rétablir Internet' : 'Couper Internet';
    $('#out-here').textContent = cut ? 'Résumé prêt. La coupure ne change rien.' : 'Résumé prêt. Le mail n’a pas quitté l’appareil.';
    $('#out-away').textContent = cut ? 'Pas de résumé : le mail ne peut pas partir.' : 'Résumé prêt. Le texte du mail est passé par les serveurs d’une entreprise.';
    ia.classList.remove('play');
    void ia.offsetWidth; // relance l'animation
    ia.classList.add('play');
  }
  compare(false);
  $('#net').addEventListener('click', () => compare(!$('#ia').classList.contains('cut')));
  new IntersectionObserver(([x], me) => { if (x.isIntersecting) { me.disconnect(); compare($('#ia').classList.contains('cut')); } }, { threshold: 0.6 }).observe($('.lane'));

  // La dernière version publiée dont le commit a réussi le banc (tests.yml sur dev). Demandé à GitHub en arrivant sur la section.
  const API = 'https://api.github.com/repos/breizh-apps56612/Mon-courrier', THEMES = 331; // 331 : première version avec les six apparences
  const get = async (path) => { const r = await fetch(API + path, { signal: AbortSignal.timeout(10000) }); if (!r.ok) throw new Error(r.status); return r.json(); };
  let versions;
  const findVersions = () => (versions ??= Promise.all([
    get('/releases?per_page=60'), get('/actions/workflows/tests.yml/runs?branch=dev&status=success&per_page=60'),
  ]).then(([releases, { workflow_runs: runs }]) => {
    const green = new Set(runs.filter((x) => x.event !== 'workflow_dispatch').map((x) => x.head_sha));
    const list = releases.map((x) => ({ n: +(x.tag_name.match(/^build-(\d+)$/) || [])[1], sha: x.target_commitish, date: x.published_at, url: x.assets.find((y) => y.name.endsWith('.apk'))?.browser_download_url }))
      .filter((x) => x.n && x.url).sort((p, q) => q.n - p.n);
    return { last: list[0], good: list.find((x) => green.has(x.sha)) };
  }).catch(async () => { // GitHub limite les demandes par adresse : secours avec la version validée notée à la mise en ligne.
    const good = await (await fetch('version.json')).json();
    return { last: good, good };
  }));
  async function showVersions() {
    const { last, good } = await findVersions();
    if (!good) return;
    $('#apk-info').textContent = `Version ${good.n}, du ${new Date(good.date).toLocaleDateString('fr-FR', { day: 'numeric', month: 'long', year: 'numeric' })}, banc réussi.${good.n < THEMES ? ' Les six apparences arriveront avec la prochaine version validée.' : ''}`;
    if (last.n > good.n) {
      const a = Object.assign(document.createElement('a'), { href: last.url, textContent: `Essayer la version ${last.n}` });
      $('#apk-new').replaceChildren(a, ', plus récente mais pas encore validée par le banc.');
    }
  }
  new IntersectionObserver(([x], me) => { if (x.isIntersecting) { me.disconnect(); showVersions().catch(() => {}); } }, { rootMargin: '400px' }).observe($('#installer'));
  $('#apk').addEventListener('click', async (e) => {
    e.preventDefault();
    const page = e.currentTarget.href;
    try {
      location.href = (await findVersions()).good.url;
    } catch {
      $('#apk-info').textContent = 'GitHub ne répond pas. La page des versions s’ouvre, sans indiquer lesquelles ont réussi le banc.';
      location.href = page;
    }
  });

  new IntersectionObserver(([x]) => { $('.top').classList.toggle('far', !x.isIntersecting); }, { rootMargin: '-70px 0px 0px' }).observe($('.picks'));
  paint();
  Demo.setLook(state.look);
}
