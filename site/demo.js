/* La démo de l'appli : mêmes écrans que LookCasiers.kt, LookUnParUn.kt, LookRead.kt, LookMenu.kt, AiHome.kt, InsightView.kt,
   LookPaysage.kt, LookCadran.kt, LookMosaique.kt, LookOrigami.kt et LookMoreMenu.kt. */
const ICONS = {
  menu: 'M4 7h16M4 12h16M4 17h10', search: 'M4.5 11a6.5 6.5 0 1 0 13 0a6.5 6.5 0 1 0 -13 0M16 16l4.500 4.500',
  back: 'M20 12H5m6-6.500L4.500 12l6.500 6.500', pen: 'M4 20l1-4.500L16.500 4a2 2 0 0 1 3 3L8.500 19z',
  spark: 'M12 3.500l2 6.500 6.500 2-6.500 2-2 6.500-2-6.500-6.500-2 6.500-2z', archive: 'M4 4.500h16v4H4zM5.500 8.500v11h13v-11M10 12.500h4',
  clock: 'M3.500 12a8.500 8.500 0 1 0 17 0a8.500 8.500 0 1 0 -17 0M12 7v5l3.500 2', trash: 'M4 6.500h16M9 6.500V4h6v2.500M6 6.500 7 20h10l1-13.500',
  reply: 'M9.500 5 4 10.500 9.500 16M4.500 10.500H14a6 6 0 0 1 6 6V19', close: 'm6 6 12 12M18 6 6 18',
  clip: 'm19 11-7.500 7.500a4.500 4.500 0 0 1-6.500-6.500L13 4.200a3 3 0 0 1 4.300 4.300L9.500 16.200a1.400 1.400 0 0 1-2-2l7-7',
  inbox: 'M4 4.500h16v15H4zM4 14h4.500l1.500 2.500h4l1.500-2.500H20', send: 'M4 12 3.500 4.500 21 12 3.500 19.500zM4 12h8',
  draft: 'M6 3.500h8l4 4v13H6zM9 12h6M9 16h4', spam: 'M3.500 12a8.500 8.500 0 1 0 17 0a8.500 8.500 0 1 0 -17 0M12 7.500v5.500M12 16v.5',
  gear: 'M4 7h9M17 7h3M4 17h3M11 17h9M13 7a2 2 0 1 0 4 0a2 2 0 1 0 -4 0M7 17a2 2 0 1 0 4 0a2 2 0 1 0 -4 0',
  broom: 'M12 3v8M7 11h10l2 9.500H5zM10 20v-4M14 20v-4', next: 'm9 5.500 6.500 6.500L9 18.500', check: 'm5 12.500 4.500 4.500L19 7.500',
  moon: 'M19.500 14.500A8 8 0 0 1 9.500 4.500a8 8 0 1 0 10 10z', rows: 'M4 6h2M4 12h2M4 18h2M9.500 6H20M9.500 12H20M9.500 18H20',
  tools: 'M4 9h16v10.500H4zM8.500 9V5.500h7V9M4 13.500h16M10 12v3M14 12v3', palette: 'M12 3.5a8.5 8.5 0 1 0 0 17c1.5 0 2-1 1.5-2.2-0.6-1.5.3-2.8 2-2.8h2c1.8 0 3-1.2 3-3.2C20.5 7.2 16.7 3.5 12 3.5zM8 11v0.3M11 7.5v0.3M15.5 8.5v0.3',
  done: 'M3.500 12a8.500 8.500 0 1 0 17 0a8.500 8.500 0 1 0 -17 0M8.500 12.500l2.500 2.500 4.500-5.500',
  ticket: 'M3.500 6.500h17V10a2 2 0 0 0 0 4v3.500h-17V14a2 2 0 0 0 0-4zM14 7v2M14 11v2M14 15v2', copy: 'M8.500 8.500h11v11h-11zM15.500 8.500v-4h-11v11h4',
  folder: 'M3.5 5.5h6l2 2.5h9v11h-17z', image: 'M4 4.5h16v15H4zM4 16l4.5-4.5 4 4 3-3L20 17M15 8.5v0.3', compass: 'M12 3.5c4 0 6.500 2.800 6.500 6.300C18.500 14.500 12 20.500 12 20.500S5.500 14.500 5.500 9.800C5.500 6.300 8 3.500 12 3.500zM9.800 9.800a2.200 2.200 0 1 0 4.400 0a2.200 2.200 0 1 0 -4.400 0', shield: 'M12 3.500l7.500 2.500v5.500c0 4.500-3 7.500-7.500 9-4.500-1.500-7.500-4.500-7.500-9V6z',
  pin: 'M12 20.5c-4-4.3-6-7.4-6-10.3a6 6 0 0 1 12 0c0 2.9-2 6-6 10.3zM9.8 10a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0 -4.4 0', bag: 'M5.500 20V11a6.5 6.5 0 0 1 13 0v9zM9.5 5V3.500h5V5M8.5 20v-5.500h7V20M9 10.500h6', euro: 'M17 6a7 7 0 1 0 0 12M5 10h9M5 14h9', mail: 'M4 5.500h16v13H4zM4 6.500l8 6 8-6',
  bell: 'M6 16.500V11a6 6 0 0 1 12 0v5.500l1.500 1.500h-15zM10 20.500h4', grid: 'M4 4h7v7H4zM13.500 4H20v4h-6.500zM13.500 10.500H20V20h-6.500zM4 13.500h7V20H4z',
};
const icon = (name, size = 22, label) => `<svg class="i" width="${size}" height="${size}" viewBox="0 0 24 24" ${label ? `role="img" aria-label="${label}"` : 'aria-hidden="true"'}><path d="${ICONS[name]}"/></svg>`;

const LOOKS = ['casiers', 'unparun', 'paysage', 'cadran', 'mosaique', 'origami'];
// Les pliages de LookFigures.kt : couleur, puis points dans un carré de 100.
const FIGURES = {
  crane: ['DDE4EE 6 26 30 46 40 40', 'B4C0D3 6 26 2 32 14 33', 'FFFFFF 30 46 58 4 62 52', 'DDE4EE 62 52 58 4 78 38', 'B4C0D3 30 46 62 52 50 74', 'FFFFFF 62 52 98 22 70 60', 'DDE4EE 50 74 62 52 70 60'],
  boat: ['FFFFFF 4 56 96 56 78 80 22 80', 'B4C0D3 22 80 50 56 78 80', 'DDE4EE 50 10 50 54 20 54', 'FFFFFF 50 10 50 54 80 54'],
  plane: ['FFFFFF 2 46 98 10 40 58', 'B4C0D3 98 10 40 58 46 84', 'DDE4EE 98 10 46 84 58 62', 'FFFFFF 98 10 58 62 80 72'],
  box: ['DDE4EE 50 16 92 34 50 52 8 34', 'FFFFFF 8 34 50 52 50 92 8 72', 'B4C0D3 92 34 50 52 50 92 92 72', 'FFFFFF 30 25 40 21 82 39 72 43'],
  fox: ['DDE4EE 8 8 42 36 12 50', 'B4C0D3 92 8 58 36 88 50', 'FFFFFF 42 36 58 36 50 86', 'FFFFFF 12 50 42 36 50 86', 'DDE4EE 88 50 58 36 50 86', '14243A 42 76 58 76 50 90', '14243A 27 50 38 52 33 57', '14243A 73 50 62 52 67 57'],
  fish: ['FFFFFF 4 50 40 22 40 78', 'DDE4EE 40 22 72 50 40 50', 'B4C0D3 40 78 72 50 40 50', 'FFFFFF 72 50 96 28 88 50', 'DDE4EE 72 50 96 72 88 50'],
  butterfly: ['FFFFFF 47 44 4 12 10 52', 'B4C0D3 47 44 10 52 34 58', 'DDE4EE 47 48 34 58 18 60', 'FFFFFF 47 48 18 62 30 88', 'DDE4EE 53 44 96 12 90 52', 'B4C0D3 53 44 90 52 66 58', 'FFFFFF 53 48 66 58 82 60', 'DDE4EE 53 48 82 62 70 88', '14243A 50 28 54 48 50 78 46 48'],
  bolt: ['FFFFFF 58 4 22 54 48 54', 'DDE4EE 48 54 78 44 40 96', 'B4C0D3 58 4 48 54 78 44'],
};
const figure = (name, size) => `<svg class="fig" width="${size}" height="${size}" viewBox="0 0 100 100" aria-hidden="true">${FIGURES[name].map((f) => `<polygon fill="#${f.slice(0, 6)}" points="${f.slice(7)}"/>`).join('')}</svg>`;
const Demo = (() => {
  const CATS = [['PEOPLE', 'Personnes'], ['BANK', 'Banque et factures'], ['PARCELS', 'Colis'], ['SERVICES', 'Services et comptes'], ['SOCIAL', 'Réseaux sociaux'], ['PROMO', 'Promos']];
  const NAME = Object.fromEntries(CATS);
  const TODO = ['PEOPLE', 'BANK', 'PARCELS'];
  const TODO_SERVICES = ['Santé et rendez-vous', 'Voyages', 'Contrats et abonnements'];
  // Les dates suivent le jour de la visite, pour que la démo reste juste toute l'année.
  const day = (n) => { const d = new Date(); d.setHours(12, 0, 0, 0); d.setDate(d.getDate() + n); return d; };
  const say = (n, how) => day(n).toLocaleDateString('fr-FR', how).replace(/^1 /, '1er ');
  const week = (n) => say(n, { weekday: 'long' }), date = (n) => say(n, { day: 'numeric', month: 'long' }), short = (n) => say(n, { day: 'numeric', month: 'short' }), full = (n) => `${week(n)} ${date(n)}`;
  const month = say(0, { month: 'long' }), ofMonth = (/^[ao]/.test(month) ? 'd’' : 'de ') + month, cap = (t) => t[0].toUpperCase() + t.slice(1);
  const dayWord = (n) => (n === 0 ? 'Aujourd’hui' : n === 1 ? 'Demain' : n < 7 ? cap(week(n)) : date(n));
  // Les gestes proposés par l'IA sous un mail : nom, détail, icône, couleur, ce qu'ils font.
  const YES = ['Dire oui', 'réponse à relire', 'reply', 'reply', 'Dans l’appli, l’IA écrit la réponse et tu la relis.'];
  const NO = ['Dire non', 'avec un mot gentil', 'reply', 'quiet', 'Dans l’appli, l’IA écrit la réponse et tu la relis.'];
  const REMIND = (when) => ['Rappel', when, 'clock', 'clock', `Dans l’appli, un rappel arrive ${when}.`];
  const AGENDA = (day) => ['Agenda', day, 'ticket', 'day', 'Dans l’appli, ton agenda s’ouvre déjà rempli.'];
  const START = [
    { who: 'Maman', subj: 'Repas de famille', prev: `On se retrouve ${week(3)} à 19 h à la maison. Tu peux apporter le dessert ?`, time: '08:30', cat: 'PEOPLE', sub: 'Famille', unread: 1, label: 'Réponse attendue', task: ['Répondre à Maman', 1], due: [3, 'MEETING', '19 h'], ai: `Repas de famille ${week(3)} à 19 h, à la maison. Maman te demande d’apporter le dessert.`, replies: 1, moves: [YES, NO, AGENDA(`${week(3)} à 19 h`)], body: ['Coucou,', `On se retrouve ${week(3)} à 19 h à la maison. Tu peux apporter le dessert ? Ta tante vient avec les enfants, on sera neuf.`, 'Bisous, Maman'] },
    { who: 'Relais du Bourg', subj: 'Ton colis t’attend', prev: 'Il est arrivé au point relais. Pense à prendre une pièce d’identité.', time: '08:05', cat: 'PARCELS', sub: 'À retirer', unread: 1, ai: 'Ton colis est au point relais. Il te faudra une pièce d’identité.', moves: [REMIND('demain à 9 h')] },
    { who: 'Cabinet du Lac', subj: 'Rappel de ton rendez-vous', prev: `Chez le dentiste ${full(2)} à 14 h 30.`, time: '07:50', cat: 'SERVICES', sub: 'Santé et rendez-vous', unread: 1, folder: 'Santé', label: `Rendez-vous le ${short(2)}`, due: [2, 'MEETING', '14 h 30'], facts: [['Rendez-vous', `${cap(full(2))} à 14 h 30`]], ai: `Rendez-vous chez le dentiste ${week(2)} à 14 h 30.`, moves: [['Y aller', 'ouvrir le plan', 'compass', 'day', 'Dans l’appli, ton appli de plan s’ouvre sur cette adresse.'], AGENDA(`${week(2)} à 14 h 30`)],
      body: ['Bonjour,', `Nous t’attendons ${full(2)} à 14 h 30, au 12 rue des Lilas.`, 'Pense à prendre ta carte Vitale.', 'À bientôt, Cabinet du Lac'] },
    { who: 'Volt Énergie', subj: `Ta facture ${ofMonth}`, prev: `Montant : 64,20 €, à régler avant le ${date(6)}. La facture est en pièce jointe.`, time: '07:12', cat: 'BANK', sub: 'Factures', detail: 'Énergie', unread: 1, file: 1, facts: [['Montant', '64,20 €']], folder: 'Logement', amount: '64,20 €', due: [6, 'PAY'], label: `À payer avant le ${short(6)}`, task: ['Payer 64,20 € à Volt Énergie', 3], ai: `64,20 € à payer avant le ${date(6)}.`, moves: [REMIND(`${week(4)} à 9 h`), AGENDA(date(6)), ['C’est payé', 'ne plus en parler', 'check', 'quiet']],
      risk: ['8 € de frais de retard s’ajoutent.', 'Passé ce délai, des frais de retard de 8 € s’appliquent.'], body: ['Bonjour,', `Montant : 64,20 €, à régler avant le ${date(6)}. La facture est en pièce jointe.`, 'Passé ce délai, des frais de retard de 8 € s’appliquent.', 'À bientôt, Volt Énergie'] },
    { who: 'Colis Express', subj: 'Livraison prévue demain', prev: 'Ton colis sera livré demain entre 9 h et 13 h.', time: '06:40', cat: 'PARCELS', sub: 'En livraison', unread: 1, due: [1, 'PARCEL'], facts: [['Numéro de suivi', 'CE 0000 1234']], ai: 'Ton colis arrive demain entre 9 h et 13 h.', moves: [['Copier', 'le n° de suivi', 'copy', 'reply', 'Dans l’appli, le numéro de suivi est copié.']] },
    { who: 'Boutique Lilas', subj: '20 % sur la maison', prev: 'Dernière semaine pour en profiter.', time: '06:00', cat: 'PROMO', sub: 'Offres et soldes', unread: 1 },
    { who: 'Réseau Pro', subj: '2 personnes ont vu ton profil', prev: 'Découvre qui s’intéresse à toi.', time: '05:30', cat: 'SOCIAL', sub: 'Réseau Pro', unread: 1 },
    { who: 'Nolwenn', subj: 'Photos de la randonnée', prev: 'Voici les photos de dimanche. On remet ça le mois prochain ?', time: 'Hier', cat: 'PEOPLE', sub: 'Amis', unread: 1, file: 1, label: 'Réponse attendue', task: ['Répondre à Nolwenn', 1], ai: 'Nolwenn envoie les photos de dimanche et propose une autre randonnée le mois prochain.', replies: 1, moves: [YES, NO] },
    { who: 'Ciné Maison', subj: 'Ton essai gratuit se termine bientôt', prev: `Il se termine le ${date(5)}. Ensuite, 9,99 € par mois.`, time: 'Hier', cat: 'SERVICES', sub: 'Contrats et abonnements', contract: ['Fin d’essai gratuit', `Ton essai gratuit chez Ciné Maison se termine le ${date(5)}.`, 'euro|Ensuite, 9,99 € par mois'], ai: `Ton essai gratuit se termine le ${date(5)}, puis l’abonnement coûte 9,99 € par mois.`, moves: [REMIND(`${week(4)} à 9 h`), AGENDA(date(5))] },
    { who: 'Club de foot', subj: 'Entraînements du mois prochain', prev: 'Reprise le mois prochain à 18 h 30, au stade.', time: 'Hier', cat: 'PEOPLE', sub: 'Associations', ai: 'Les entraînements reprennent le mois prochain, à 18 h 30.' },
    { who: 'Fibre Ouest', subj: `Facture internet ${ofMonth}`, prev: `Prélèvement de 29,99 € le ${date(9)}.`, time: 'Hier', cat: 'BANK', sub: 'Factures', detail: 'Internet', file: 1, folder: 'Logement', facts: [['Montant', '29,99 €']], ai: `29,99 € seront prélevés le ${date(9)}.` },
    { who: 'Boutique Lilas', subj: 'Merci pour ta commande', prev: 'On prépare ton colis.', time: 'Hier', cat: 'PARCELS', sub: 'Commandes' },
    { who: 'Banque du Port', subj: `Ton relevé ${ofMonth}`, prev: 'Il est disponible dans ton espace.', time: 'Hier', cat: 'BANK', sub: 'Comptes et virements' },
    { who: 'Mutuelle Armor', subj: 'Remboursement de 23 €', prev: 'Le virement arrive sous 3 jours.', time: 'Hier', cat: 'BANK', sub: 'Santé et assurance', folder: 'Santé', facts: [['Montant', '23 €']], ai: '23 € te sont remboursés, le virement arrive sous 3 jours.' },
    { who: 'Cinéma Le Phare', subj: 'Les films de la semaine', prev: 'Quatre sorties à ne pas manquer.', time: 'Hier', cat: 'PROMO', sub: 'Newsletters' },
  ];
  const root = document.getElementById('demo');
  let look = 'casiers', mails, s;
  const reset = () => { mails = START.map((m, id) => ({ ...m, id })); s = { page: 'home', cat: null, sub: null, detail: null, mail: null, from: 'home', pick: null, toast: null, undo: null, lists: 1, hill: null, day: null, turn: 0, tile: null, pleat: null }; };
  reset();

  const here = () => mails.filter((m) => !m.gone);
  const of = (cat) => here().filter((m) => m.cat === cat);
  const unread = (list) => list.filter((m) => m.unread).length;
  const uniq = (list) => [...new Set(list.filter(Boolean))];
  const sorted = (list) => uniq(list).sort((a, b) => (a === 'Autres') - (b === 'Autres') || a.localeCompare(b, 'fr'));
  const act = (name, value = '') => `data-a="${name}" data-v="${value}"`;
  const pal = (cat) => `background:var(--${cat});color:var(--${cat}t)`;
  const ib = (name, label, a, size = 24) => `<button class="ib" ${a} aria-label="${label}">${icon(name, size)}</button>`;
  const subs = () => (s.cat ? sorted(of(s.cat).map((m) => m.sub)) : []);
  const details = () => (s.sub ? sorted(of(s.cat).filter((m) => m.sub === s.sub).map((m) => m.detail)) : []);
  const shown = () => (s.cat ? of(s.cat) : here()).filter((m) => (!s.sub || m.sub === s.sub) && (!s.detail || m.detail === s.detail));

  /* Ce que l'IA dit d'elle-même : AiHome.kt et InsightView.kt */
  const tile = (label, sentence, moves = [], more = '', tint = 'say', foot = '') => `<div class="ai k-${tint}"><div class="t-${tint}">${look === 'paysage' && tint === 'say' ? `<svg class="wave" viewBox="0 -36 390 56" preserveAspectRatio="none" aria-hidden="true"><path d="${WAVES[0]}"/></svg>` : ''}<small>${icon('spark', 16)}${label}</small>${sentence ? `<p>${sentence}</p>` : ''}</div>${more}
    ${moves.length ? `<div class="moves">${moves.map(([t, d, i, c, a]) => `<button class="t-${c}" ${a}>${icon(i)}<span><b>${t}</b><small>${d}</small></span></button>`).join('')}</div>` : ''}${foot}</div>`;
  const contracts = () => here().filter((m) => m.contract && !m.settled), meetings = () => here().filter((m) => m.due && m.due[1] === 'MEETING' && !m.met);
  const waiting = () => tasks().length + contracts().length + meetings().length;
  const tasks = () => here().filter((m) => m.task && !m.done);
  const aiMenu = () => {
    const n = here().filter((m) => !['PROMO', 'SOCIAL'].includes(m.cat)).length, left = waiting();
    return tile('L’IA de ton téléphone', `J’ai lu ${n} mails. ${!left ? 'Rien ne t’attend, aucune promesse en retard.' : left === 1 ? 'Une seule chose t’attend.' : `${left} choses t’attendent.`}`, [
      ['À faire', !left ? 'ce que j’ai repéré' : left === 1 ? '1 chose repérée' : `${left} choses repérées`, 'check', 'day', act('todo')],
      ['Dossiers', 'voiture, santé, école…', 'folder', 'reply', act('say', 'Dans l’appli, tes mails et leurs fichiers sont réunis par sujet.')], ['Registre', 'ce que l’IA a fait', 'clock', 'quiet', act('say', 'Dans l’appli, le registre de l’IA s’ouvre ici.')]]);
  };
  const plan = () => {
    const all = tasks(), list = all.filter((m) => !m.skip), first = list[0];
    if (list.length < 2) return '';
    return tile(`Si tu as ${list.reduce((n, m) => n + m.task[1], 0)} minutes`, list.length === all.length ? `De quoi tout régler : ${list.length} choses, et il ne restera rien en attente.` : `Tu peux régler ${list.length} choses tout de suite.`, [
      ['J’y vais', 'par la première', 'next', 'reply', act('open', first.id)], ['C’est réglé', 'passer à la suite', 'check', 'day', act('done', first.id)], ['Passer', 'pas celle-là', 'clock', 'quiet', act('skip', first.id)],
    ], `<div class="t-quiet steps">${list.map((m) => `<button ${act('open', m.id)}><b>${m.task[0]}</b><small>environ ${m.task[1]} min</small></button>`).join('')}</div>`);
  };
  const lines = (list) => `<div class="t-quiet facts2">${list.map((x) => x.split('|')).map(([i, x]) => `<p>${icon(i, 20)}<span>${x}</span></p>`).join('')}</div>`;
  const dayTiles = () => meetings().filter((m) => m.cat === 'SERVICES').map((m) => tile('Le jour J', `${cap(full(m.due[0]))} à ${m.due[2]} : ${m.subj}`, [
    ['Y aller', 'ouvrir le plan', 'compass', 'say', act('say', 'Dans l’appli, ton appli de plan s’ouvre sur cette adresse.')], ['Agenda', 'l’y noter', 'ticket', 'reply', act('say', 'Dans l’appli, ton agenda s’ouvre déjà rempli.')], ['Mail', 'le relire', 'next', 'quiet', act('open', m.id)],
  ], lines(['pin|12 rue des Lilas', 'bag|À prendre : carte Vitale']), 'day')).join('');
  const contractTiles = () => contracts().map((m) => tile(`Le gardien des contrats · ${m.contract[0]}`, m.contract[1], [
    ['Résilier', 'la lettre est prête à relire', 'reply', 'reply', act('say', 'Dans l’appli, l’IA écrit la lettre et tu la relis avant de l’envoyer.')], ['Mail', 'le relire', 'next', 'quiet', act('open', m.id)], ['Je garde', 'ne plus en parler', 'check', 'day', act('keep', m.id)],
  ], lines([m.contract[2], 'mail|Vérifie à qui part la lettre : certaines entreprises ne lisent pas les réponses à leurs mails.']), 'clock')).join('');
  /* À faire : TodoActivity.kt, DayPlan.kt et ContractGuard.kt */
  const todoPage = () => {
    const part = (title, name, list) => (list.length ? `<h4>${icon(name)}${title} (${list.length})</h4>${list.map((m) => `<button class="job" ${act('open', m.id)}><b>${m.who}</b><span>${m.ai}</span><span>${m.subj}</span></button><div class="pills"><button class="main" ${act('say', 'Dans l’appli, un rappel arrive par une notification.')}>Me le rappeler</button><button ${act(name === 'clock' ? 'met' : 'done', m.id)}>C’est fait</button></div>`).join('')}` : '');
    const all = tasks(), met = meetings(), pay = (m) => m.cat === 'BANK';
    return `<div class="r-top">${ib('back', 'Retour', act('menu'))}<span>À faire</span></div><div class="scroll todo"><p class="intro">${all.length + met.length ? 'Repéré dans ta boîte de réception. Touche une ligne pour ouvrir le mail.' : 'Rien à faire repéré dans ta boîte de réception.'}<br>Vérifié par l’IA sur ton téléphone. Elle peut se tromper ou en oublier.</p>${dayTiles()}${contractTiles()}${plan()}
      ${part('Factures à payer', 'draft', all.filter(pay))}${part('Rendez-vous', 'clock', met)}${part('Réponses attendues', 'reply', all.filter((m) => !pay(m)))}</div>`;
  };
  const aiMail = (m) => {
    const talk = `${m.folder ? `<button class="talk t-quiet" ${act('say', `Dans l’appli, le dossier ${m.folder} s’ouvre, avec ses mails et ses fichiers.`)}><b>Dans ton dossier ${m.folder}</b>${icon('next', 20)}</button>` : ''}<button class="talk t-quiet" ${act('say', 'Dans l’appli, l’Assistant s’ouvre avec ce mail.')}>${icon('spark', 20)}<b>En parler avec l’Assistant</b>${icon('next', 20)}</button>`;
    if (['PROMO', 'SOCIAL'].includes(m.cat)) return tile('L’IA a rangé ce mail avec les publicités et réseaux. Rien ne t’attend ici.', '', [], '', 'quiet', talk);
    if (!m.ai || m.done) return tile('L’IA a lu ce mail. Il ne te demande rien.', '', [], '', 'quiet', talk);
    return tile('L’IA a lu ce mail', m.ai, (m.moves || []).map(([t, d, i, c, say]) => [t, d, i, c, say ? act('say', say) : act('done', m.id)]),
      m.risk ? `<div class="t-warn risk"><small>Si tu ne fais rien</small><b>${m.risk[0]}</b><small>Écrit dans le mail : « ${m.risk[1]} »</small></div>` : '', 'say', talk);
  };
  const listsCard = () => (s.lists ? `<div class="lists"><b>1 liste que tu ne lis jamais</b><p>Boutique Lilas</p><div><button class="main" ${act('say', 'Dans l’appli, la demande part seulement après ton accord.')}>Me désabonner</button><button ${act('lists')}>Pas maintenant</button></div></div>` : '');

  /* Casiers */
  const tabs = (labels, selected, name) => `<div class="tabs">${[['', 'Tout'], ...labels].map(([v, t]) => `<button ${act(name, v)} aria-pressed="${(selected || '') === v}">${t}</button>`).join('')}</div>`;
  const cHome = () => {
    const all = here(), first = all[0];
    const today = cap(full(0));
    const cell = ([k, t], i) => { const l = of(k); return `<button class="cell ${i ? '' : 'big'}" style="${pal(k)}" ${act('cat', k)}><b>${t}</b><span class="who">${l[0] ? l[0].who : 'Aucun mail'}${!i && l[0] ? `<em>${l[0].subj}</em>` : ''}</span><strong aria-label="${unread(l)} non lus">${unread(l)}</strong></button>`; };
    return `<div class="scroll"><div class="c-title"><div><small>${today}</small><h3>${unread(all)} non lus</h3></div>${ib('search', 'Chercher', act('say', 'Dans l’appli, tu cherches ici avec tes mots.'))}${ib('menu', 'Ouvrir le menu', act('menu'), 28)}</div>
      <div class="cells"><button class="cell last" ${act('cat')}><b>Derniers reçus</b><span class="who">${first ? `${first.who}, ${first.subj}` : 'Aucun mail'}</span>${icon('next', 28)}</button>${CATS.map(cell).join('')}</div>${listsCard()}
      <h4>Dernier courrier</h4>${all.map((m) => `<button class="lrow ${m.unread ? 'new' : ''}" ${act('open', m.id)}><i style="${pal(m.cat)}">${m.time}</i><span><b>${m.who}</b><em>${m.subj}</em></span></button>`).join('')}</div>
      <div class="c-bar"><button ${act('say', 'Dans l’appli, l’Assistant s’ouvre ici.')}>${icon('spark')}Assistant</button><button ${act('say', 'Dans l’appli, tu écris ton mail ici.')}>${icon('pen')}Écrire</button></div>`;
  };
  const cList = () => {
    const style = s.cat ? pal(s.cat) : 'background:var(--night);color:var(--onNight)', sb = subs(), dt = details();
    return `<div class="c-head" style="${style}"><div class="line">${ib('back', 'Retour', act('home'))}<span></span>${ib('menu', 'Ouvrir le menu', act('menu'), 28)}</div>
      <div class="c-name"><h3>${s.cat ? NAME[s.cat] : 'Tout le courrier'}</h3><strong>${unread(s.cat ? of(s.cat) : here())}</strong></div>
      ${!s.cat ? tabs(CATS, null, 'cat') : sb.length > 1 ? tabs(sb.map((x) => [x, x]), s.sub, 'sub') : ''}</div>
      ${dt.length > 1 ? tabs(dt.map((x) => [x, x]), s.detail, 'detail').replace('tabs', 'tabs under') : ''}
      <div class="scroll">${shown().map((m) => row(m)).join('') || '<p class="empty">Ce casier est vide.</p>'}</div>`;
  };
  const row = (m) => `<button class="row ${m.unread ? 'new' : ''}" ${act('open', m.id)}><span class="line"><b>${m.who}</b>${m.file ? icon('clip', 16, 'Pièce jointe') : ''}<time>${m.time}</time></span><span class="subj">${m.subj}</span>${m.ai ? `<em class="got">✦ ${m.ai}</em>` : `<em>${m.prev}</em>`}</button>`;

  /* Un par un */
  const todo = () => here().filter((m) => m.kept || (m.unread && (TODO.includes(m.cat) || TODO_SERVICES.includes(m.sub))));
  const why = (m) => (m.label && !m.done ? m.label : !m.unread ? 'Déjà lu, à ranger' : m.cat === 'PEOPLE' ? 'Quelqu’un t’écrit' : m.sub);
  const uHome = () => {
    const t = todo(), m = t[0];
    const btn = (a, n, l) => `<button ${act(a, m.id)}>${icon(n)}${l}</button>`;
    return `<div class="scroll pad"><h3>${!m ? 'Tout est traité.' : t.length === 1 ? '1 mail t’attend' : `${t.length} mails t’attendent`}</h3>
      ${m ? '' : `<p class="calm">Le reste est rangé ci-dessous, sans urgence.</p>`}
      <button class="allm" ${act('cat')}>${icon('rows', 24)}<b>Voir tous mes mails</b><b>${here().length}</b>${icon('next')}</button>
      ${m ? `<div class="stack n${Math.min(t.length, 3)}"><article><button class="read" ${act('open', m.id)}><span class="line"><mark>${why(m)}</mark>${m.file ? icon('clip', 20, 'Pièce jointe') : ''}</span><small>${m.who}, ${m.time.toLowerCase()}</small><b>${m.subj}</b>${m.ai ? `<em class="got">${icon('spark', 20, 'L’IA a compris')}<span>${m.ai}</span></em>` : `<em>${m.prev}</em>`}</button>
        <button class="main" ${act('answer', m.id)}>${icon('reply')}Répondre</button><div class="three">${btn('archive', 'archive', 'Archiver')}${btn('later', 'clock', 'Plus tard')}${btn('trash', 'trash', 'Jeter')}</div>
        <button class="seen" ${act('seen', m.id)}>C’est vu, au suivant ${icon('next', 18)}</button></article></div>` : `<button class="main again" ${act('reset')}>Recommencer la démo</button>`}
      ${listsCard()}<h4>Déjà rangé</h4>${CATS.map(([k, n]) => `<button class="crow" ${act('cat', k)}><span><b>${n}</b><em>${uniq(of(k).map((x) => x.who)).slice(0, 3).join(', ') || 'Aucun mail'}</em></span><strong>${of(k).length}</strong></button>`).join('')}</div>`;
  };
  const uList = () => {
    const sb = subs(), dt = details(), word = (p, t) => `<button ${act('pick', p)} aria-expanded="${s.pick === p}">${t || 'tout'}</button>`;
    const opts = s.pick === 'cat' ? CATS : (s.pick === 'sub' ? sb : dt).map((x) => [x, x]);
    return `<div class="phrase">Montre-moi ${word('cat', NAME[s.cat])}${sb.length > 1 ? ` rayon ${word('sub', s.sub)}` : ''}${dt.length > 1 ? ` puis ${word('detail', s.detail)}` : ''}</div>
      ${s.pick ? `<div class="opts">${[['', 'Tout'], ...opts].map(([v, t]) => { const on = (s[s.pick] || '') === v; return `<button ${act(s.pick, v)} aria-pressed="${on}">${t}${on ? icon('check') : ''}</button>`; }).join('')}</div>` : ''}
      <div class="scroll sheet">${shown().map((m) => row(m)).join('') || '<p class="empty">Rien ici pour le moment.</p>'}</div>`;
  };
  /* Ce que les trois autres apparences ont en commun : LookMore.kt */
  const HOME = { unparun: ['check', 'À traiter'], paysage: ['image', 'Paysage'], cadran: ['clock', 'Mes jours'], mosaique: ['rows', 'Mosaïque'], origami: ['rows', 'Plis'] };
  const rank = (m) => (m.due && m.due[1] !== 'PARCEL' && m.due[0] <= 3) || (m.cat === 'PEOPLE' && (m.unread || (m.task && !m.done))) ? 0 : m.due && m.due[1] !== 'PARCEL' ? 1 : 2;
  const important = (limit) => {
    const first = here().filter((m) => todo().includes(m) || (m.task && !m.done) || (m.due && m.due[1] !== 'PARCEL'));
    first.sort((a, b) => rank(a) - rank(b) || a.id - b.id);
    return [...first, ...here().filter((m) => !first.includes(m)).sort((a, b) => (b.unread || 0) - (a.unread || 0) || a.id - b.id)].slice(0, limit);
  };
  const buttons = () => `<div class="tb">${ib('search', 'Chercher', act('say', 'Dans l’appli, tu cherches ici avec tes mots.'))}${ib('menu', 'Ouvrir le menu', act('menu'), 28)}</div>`;
  const unreadText = () => { const n = unread(here()); return !n ? 'Tout est lu' : n === 1 ? '1 non lu' : `${n} non lus`; };
  const pill = (t, a, main) => `<button class="pill ${main || ''}" ${a}>${t}</button>`;
  const whole = () => `<button class="whole" ${act('cat')}><b>Voir tous mes mails</b><b>${here().length}</b>${icon('next', 20)}</button>`;
  const again = () => (here().length ? '' : pill('Recommencer la démo', act('reset'), 'main'));
  const YESNO = (m, two) => (m.replies ? pill('Dire oui', act('say', YES[4]), 'main') + (two ? pill('Dire non', act('say', NO[4]), 'second') : '') : '');

  /* Le paysage */
  const WAVES = ['M0 0C60-32 140-32 200-9.600C260 12.800 330 9.600 390-16V20H0z', 'M0-14C80 16.600 150 7.600 220-14C290-35.600 340-32 390 4V20H0z'];
  const hill = (i, n, a, inner, cls = '') => `<button class="hill ${cls}" style="--h:var(--S${i});color:var(--S${i}t)" ${a}><svg viewBox="0 -36 390 56" preserveAspectRatio="none" aria-hidden="true"><path d="${WAVES[n % 2]}"/></svg>${inner}</button>`;
  const pHome = () => {
    const list = important(4), m = list.find((x) => x.id === s.hill) || list[0], n = todo().length, text = m && (m.ai || m.subj);
    const ground = [1, 2, 3, 5];
    return `<div class="scroll land"><div class="sky"><div class="line"><b class="wind">${unreadText()}, ${!n ? 'grand beau temps' : n <= 3 ? 'temps calme' : 'le vent se lève'}</b>${buttons()}</div>
      ${m ? `<p class="from2">${m.who}, ${why(m).replace(/^./, (x) => x.toLowerCase())}</p><h3 class="${text.length > 45 ? 'long' : ''}">${text}</h3><div class="flow">${pill('Ouvrir', act('open', m.id), 'main')}${m.cat === 'PEOPLE' ? pill('Répondre', act('answer', m.id)) : ''}${pill('Archiver', act('archive', m.id))}</div>` : `<h3>Rien à l’horizon.</h3>${again()}`}</div>
      <div class="hills"><i class="sun"></i>${hill(0, 0, act('cat'), `<b>Voir tous mes mails</b><b>${here().length}</b>${icon('next', 20)}`, 'far')}
      ${list.slice().reverse().map((x, i) => { const p = i + 4 - list.length; return hill(ground[p], p + 1, act('hill', x.id), `<span><b>${x.who}</b><em>${x.subj}</em></span>${x === m ? '<i class="dot"></i>' : ''}`, `h${p}`); }).join('')}
      ${s.lists ? `<div class="near">${listsCard()}</div>` : ''}</div></div>`;
  };

  /* Le cadran */
  const RING = { PARCEL: ['PARCELS', 'Ton colis'], PAY: ['BANK', 'À payer'], MEETING: ['SERVICES', 'Rendez-vous'] };
  const spot = (i, n, r) => `--x:${(r * Math.sin(2 * Math.PI * i / n)).toFixed(2)};--y:${(-r * Math.cos(2 * Math.PI * i / n)).toFixed(2)}`;
  const events = () => here().filter((m) => m.due && !m.met && !m.done && m.due[0] < 9).sort((a, b) => a.due[0] - b.due[0] || a.id - b.id);
  const dHome = () => {
    const ev = events(), at = s.day ?? (ev[0] ? ev[0].due[0] : 0), all = ev.filter((m) => m.due[0] === at), m = all[s.turn % (all.length || 1)];
    const word = m ? m.amount || RING[m.due[1]][1] : 'Rien de prévu', left = important(5 + ev.length).filter((x) => !ev.includes(x)).slice(0, 5);
    const disc = (_, i) => { const e = ev.find((x) => x.due[0] === i), d = day(i); return `<button class="disc ${e ? 'busy' : i ? '' : 'today'}" style="${spot(i, 9, 1)};${e ? pal(RING[e.due[1]][0]) : ''}" ${act('day', i)} aria-pressed="${i === at}" aria-label="${cap(full(i))}${e ? `, ${RING[e.due[1]][1]}` : ''}"><b>${d.getDate()}</b><small>${i ? say(i, { weekday: 'short' }) : 'auj.'}</small></button>`; };
    return `<div class="scroll dial"><div><div class="line top2"><h3>Tes jours qui viennent</h3>${buttons()}</div>
      <div class="ring">${[...Array(9)].map(disc).join('')}<div class="mid" aria-live="polite"><small>${dayWord(at)}</small><strong class="${word.length > 9 ? 'long' : ''}">${word}</strong>${m ? `<b>${m.who}${m.due[2] ? `, ${m.due[2]}` : ''}</b>` : ''}${all.length > 1 ? `<small>${s.turn % all.length + 1} sur ${all.length}</small>` : ''}</div></div>
      ${m ? `<div class="flow mid2">${YESNO(m)}${pill('Lire', act('open', m.id), m.replies ? '' : 'main')}${pill('Me le rappeler', act('later', m.id))}</div>` : ''}</div>
      <div class="undated">${left.length ? '<small>Sans date</small>' : again()}${left.map((x) => `<button class="u-row ${x.unread ? 'new' : ''}" ${act('open', x.id)}><i style="${pal(x.cat)}"></i><span><b>${x.who}</b><em>${x.ai || x.subj}</em></span></button>`).join('')}${whole()}${listsCard()}</div></div>`;
  };

  /* La mosaïque */
  const mHome = () => {
    const list = important(6), m = list[0], text = m && (m.ai || m.subj);
    const head = (x) => (!x.due || x.met || x.done ? null : x.due[1] === 'PAY' ? [x.amount, `à payer, ${dayWord(x.due[0]).toLowerCase()}`] : x.due[1] === 'MEETING' ? [dayWord(x.due[0]), `rendez-vous, ${x.due[2]}`] : [dayWord(x.due[0]), 'arrivée de ton colis']);
    const small = (x) => {
      const h = head(x), t = x.ai || x.subj;
      if (s.tile === x.id) return `<div class="mt" style="${pal(x.cat)}"><button ${act('tile', x.id)}>${x.who}</button><div>${[['Ouvrir', 'open'], x.cat === 'PEOPLE' ? ['Répondre', 'answer'] : ['Plus tard', 'later'], ['Archiver', 'archive']].map(([l, a]) => `<button class="ta" ${act(a, x.id)}>${l}</button>`).join('')}</div></div>`;
      return `<button class="mt" style="${pal(x.cat)}" ${act('tile', x.id)}><small>${x.who}</small>${h ? `<strong class="${h[0].length > 9 ? 'long' : ''}">${h[0]}</strong><small>${h[1]}</small>` : `<b class="${t.length > 60 ? 'long' : ''}">${t}</b><small>${x.time}</small>`}</button>`;
    };
    return `<div class="scroll mosaic"><div class="line top2"><h3>${!m ? 'Rien à savoir' : list.length === 1 ? '1 chose à savoir' : `${list.length} choses à savoir`}</h3>${buttons()}</div>
      ${m ? `<div class="mw"><button ${act('open', m.id)}><small>${m.who}, ${m.time.toLowerCase()}</small><b class="${text.length > 60 ? 'long' : ''}">${text}</b></button><div class="flow">${m.replies ? YESNO(m, 1) : pill('Répondre', act('answer', m.id), 'main') + pill('Archiver', act('archive', m.id), 'second')}</div></div>` : again()}
      <div class="mts">${list.slice(1).map(small).join('')}<button class="mt every" ${act('cat')}><small>${unreadText()}</small><strong>${here().length}</strong><b>Voir tous mes mails</b></button></div>${listsCard()}</div>
      <div class="m-bar"><button ${act('say', 'Dans l’appli, l’Assistant s’ouvre ici.')}>${icon('spark')}Demande ce que tu veux</button><button class="write" aria-label="Écrire" ${act('say', 'Dans l’appli, tu écris ton mail ici.')}>${icon('pen', 24)}</button></div>`;
  };

  /* L'origami */
  const FIG = { PEOPLE: 'crane', PARCELS: 'box', BANK: 'bolt', SOCIAL: 'butterfly', PROMO: 'fox', SERVICES: 'plane' };
  const PAPER = ['PEOPLE', 'PARCELS', 'BANK', 'SERVICES', 'SOCIAL'];
  const sheet = (i) => `${pal(PAPER[(i + 5) % 5])};--sh:var(--S${i % 5})`;
  const oHome = () => {
    const first = important(5), rest = here().filter((m) => !first.includes(m)), n = unread(here());
    const openOne = ([...first, ...rest].find((m) => m.id === s.pleat) || first[0] || {}).id;
    const pleat = (m, i) => {
      const text = m.ai || m.subj;
      return m.id === openOne
        ? `<div class="pleat open ${i % 2 ? 'up' : ''}" style="${sheet(i)}"><button ${act('open', m.id)}><b>${m.who}, ${m.time.toLowerCase()}</b><strong class="${text.length > 60 ? 'long' : ''}">${text}</strong></button><div><button class="strip" ${act('open', m.id)}>Déplier</button>${figure(FIG[m.cat], 104)}</div></div>`
        : `<button class="pleat ${i % 2 ? 'up' : ''} ${m.unread ? 'new' : ''}" style="${sheet(i)}" ${act('pleat', m.id)}><span><b>${m.who}</b><em>${m.subj}</em></span>${figure(FIG[m.cat], 44)}</button>`;
    };
    return `<div class="scroll folds"><div class="line o-top"><div><h3>${!first.length ? 'Rien de plié' : !n ? 'Tout est lu' : n === 1 ? '1 non lu' : `${n} non lus`}</h3>${first.length ? '<p>Touche un pli pour l’ouvrir</p>' : ''}</div>${buttons()}</div>
      ${first.map(pleat).join('') || again()}${listsCard()}${whole()}${rest.map(pleat).join('')}</div>
      <div class="o-bar"><button ${act('say', 'Dans l’appli, l’Assistant s’ouvre ici.')}>${icon('spark', 23)}Assistant</button><button class="write" ${act('say', 'Dans l’appli, tu écris ton mail ici.')}>${icon('pen', 23)}Écrire</button></div>`;
  };

  const nav = () => {
    const it = (a, n, l, on) => `<button ${a} ${on ? 'aria-current="page"' : ''}>${icon(n)}${l}</button>`;
    return `<div class="u-nav">${it(act('home'), ...HOME[look], s.page === 'home')}${it(act('cat'), 'inbox', 'Boîte', s.page === 'list')}<button class="write" aria-label="Écrire" ${act('say', 'Dans l’appli, tu écris ton mail ici.')}>${icon('pen', 24)}</button>${it(act('say', 'Dans l’appli, l’Assistant s’ouvre ici.'), 'spark', 'Assistant')}${it(act('menu'), 'menu', 'Menu')}</div>`;
  };

  /* Lecture et menu */
  const AI = {
    casiers: { sum: 'M3 5h17M3 11h8M3 17h4M15.500 9.500l1.900 4.600 4.600 1.900-4.600 1.900-1.900 4.600-1.900-4.600-4.600-1.900 4.600-1.900z', who: 'M3 20v-5.500h9V20M4.500 4h6v6h-6zM15.500 7V4.500h5.500v5h-3v3.500M18 17.800v0.200', ans: 'M9 4L3.500 9.500 9 15M4 9.500h9.500M12 20.500l0.500-4L19 10l3.500 3.500-6.500 6.500z' },
    unparun: { sum: 'M4 6h16M4 11.500h8M4 17h6M17 11.500l1.300 3.700 3.700 1.300-3.700 1.300-1.300 3.700-1.300-3.700-3.700-1.300 3.700-1.300z', who: 'M4.500 8a3.500 3.500 0 1 0 7 0a3.500 3.500 0 1 0 -7 0M2.500 19.500a5.500 5.500 0 0 1 11 0M15.800 8.500a2.500 2.500 0 1 1 3.600 2.200c-0.800 0.400-1.100 0.900-1.100 1.800M18.300 15.500v0.200', ans: 'M8.500 4.500L3.500 9.500l5 5M4 9.500h8.500a4 4 0 0 1 2.500 0.900M11.500 20.500l0.700-3.300 6.300-6.300a1.800 1.800 0 0 1 2.600 2.600l-6.300 6.300z' },
  };
  const chips = () => [['sum', 'Résumer', 'Dans l’appli, l’IA du téléphone résume ce mail.'], ['who', 'Qui est-ce ?', 'Dans l’appli, seul le nom de domaine est cherché sur le web.'], ['ans', 'Répondre avec l’IA', 'Dans l’appli, l’IA prépare un brouillon à relire.']]
    .map(([k, t, say]) => `<button ${act('say', say)}><svg class="i" width="18" height="18" viewBox="0 0 24 24" aria-hidden="true"><path d="${AI[look === 'casiers' ? look : 'unparun'][k]}"/></svg>${t}</button>`).join('');
  const read = () => {
    const m = mails[s.mail], path = [NAME[m.cat], m.sub, m.detail].filter(Boolean).join(' › ');
    const body = m.body || ['Bonjour,', m.prev, `À bientôt, ${m.who}`];
    const b = (a, n, l) => `<button ${act(a, m.id)} aria-label="${l}">${icon(n)}<span>${l}</span></button>`;
    return `<div class="r-top" ${look === 'casiers' || look === 'origami' ? `style="${pal(m.cat)}"` : ''}>${ib('back', 'Retour', act('close'))}<span>${path}</span></div>
      <div class="scroll paper">${look === 'origami' ? `<div class="band" style="${sheet(PAPER.indexOf(m.cat))}${m.cat === 'PROMO' ? ';background-color:var(--PROMO);--sh:var(--S5)' : ''}">${figure(FIG[m.cat], 86)}</div>` : ''}<h3>${m.subj}</h3>${aiMail(m)}<div class="chips">${chips()}</div><p class="from"><b>${m.who}</b><small>${m.time}</small></p>
      ${m.facts ? `<div class="facts">${m.facts.map(([k, v]) => `<p><small>${k} dans ce mail</small><b>${v}</b></p>`).join('')}</div>` : ''}${body.map((p) => `<p>${p}</p>`).join('')}</div>
      <div class="r-bar"><button class="main" ${look === 'casiers' ? `style="${pal(m.cat)}"` : ''} ${act('answer', m.id)}>${icon('reply')}Répondre</button>${b('archive', 'archive', 'Archiver')}${b('later', 'clock', 'Plus tard')}${b('trash', 'trash', 'Jeter')}</div>`;
  };
  const menu = () => {
    const n = unread(here());
    const folders = [['inbox', 'Réception', n], ['send', 'Envoyés'], ['draft', 'Brouillons'], ['archive', 'Archives'], ['spam', 'Indésirables'], ['trash', 'Corbeille']];
    const tools = [['search', 'Chercher'], ['clip', 'Fichiers'], ['spark', 'Assistant'], ['spark', 'L’IA'], ['broom', 'Ménage'], ['tools', 'Outils'], ['rows', 'Règles et IA'], ['palette', 'Apparence'], ['gear', 'Réglages']];
    return `<div class="scroll menu"><div class="m-top"><h3>Menu</h3>${ib('close', 'Fermer le menu', act('home'), 28)}</div><p class="acc">moi@exemple.fr</p><div class="ai-top">${aiMenu()}</div>
      <div class="folders">${look === 'cadran' ? `<div class="mid"><strong>${n}</strong><b>${n > 1 ? 'non lus' : 'non lu'}</b></div>` : ''}${folders.map(([i, t, c], k) => `<button style="${look === 'paysage' ? `--h:var(--S${k});color:var(--S${k}t)` : look === 'cadran' ? `${spot(k, 6, 1)};${pal(['PEOPLE', 'PARCELS', 'PROMO', 'SERVICES', 'BANK', 'SOCIAL'][k])}` : look === 'mosaique' && k < 4 ? pal(['S0', 'BANK', 'PARCELS', 'PEOPLE'][k]) : look === 'origami' ? sheet([0, 3, 2, 4, 1, 0][k]) : ''}" ${k ? act('say', `Dans l’appli, le dossier ${t} s’ouvre.`) : act('home')}>${look === 'paysage' ? `<svg viewBox="0 -36 390 56" preserveAspectRatio="none" aria-hidden="true"><path d="${WAVES[k % 2]}"/></svg>` : ''}${look === 'origami' ? figure(['crane', 'plane', 'fox', 'box', 'fish', 'boat'][k], k ? 58 : 112) : icon(i, 26)}<b>${t}</b>${c && look === 'origami' ? `<small>${unreadText()}</small>` : c ? `<strong>${c}</strong>` : ''}</button>`).join('')}</div>
      <div class="tools">${tools.map(([i, t]) => `<button ${t === 'Apparence' ? act('look') : act('say', `Dans l’appli, ${t} s’ouvre ici.`)}>${icon(i)}<span>${t}</span></button>`).join('')}</div></div>`;
  };

  function draw(keep) {
    const old = root.querySelector('.scroll'), y = keep && old ? old.scrollTop : 0;
    const c = look === 'casiers';
    const view = s.page === 'home' ? { casiers: cHome, unparun: uHome, paysage: pHome, cadran: dHome, mosaique: mHome, origami: oHome }[look]() : s.page === 'list' ? (c ? cList() : uList()) : s.page === 'read' ? read() : s.page === 'todo' ? todoPage() : menu();
    root.className = `screen ${c ? 'casiers' : look === 'unparun' ? 'unparun solo' : `unparun ${look}`} p-${s.page}`;
    root.innerHTML = view + (!c && (s.page === 'list' || (s.page === 'home' && !['mosaique', 'origami'].includes(look))) ? nav() : '') + `<div class="toast" role="status" ${s.toast ? '' : 'hidden'}><span>${s.toast || ''}</span>${s.undo !== null ? `<button ${act('undo')}>Annuler</button>` : ''}</div>`;
    if (y) root.querySelector('.scroll').scrollTop = y;
  }
  let timer;
  const toast = (text, undo = null) => { s.toast = text; s.undo = undo; clearTimeout(timer); timer = setTimeout(() => { s.toast = null; s.undo = null; const t = root.querySelector('.toast'); if (t) t.hidden = true; }, 5000); };
  const away = (text) => (v) => { const m = mails[v]; toast(text, { id: m.id, was: { ...m } }); m.gone = 1; if (s.page === 'read') s.page = s.from; };
  const actions = {
    home: () => { s.page = 'home'; },
    cat: (v) => Object.assign(s, { page: 'list', cat: v || null, sub: null, detail: null, pick: null }),
    sub: (v) => Object.assign(s, { sub: v || null, detail: null, pick: null }),
    detail: (v) => Object.assign(s, { detail: v || null, pick: null }),
    pick: (v) => { s.pick = s.pick === v ? null : v; },
    open: (v) => { const m = mails[v]; if (s.page === 'home' && m.unread) m.kept = 1; m.unread = 0; Object.assign(s, { from: s.page, page: 'read', mail: +v }); },
    close: () => { s.page = s.from; },
    menu: () => { s.page = 'menu'; },
    todo: () => { s.page = 'todo'; },
    say: (v) => toast(v),
    answer: () => toast('Dans l’appli, ta réponse s’ouvre ici.'),
    seen: (v) => { const m = mails[v]; toast('Marqué comme lu.', { id: m.id, was: { ...m } }); m.unread = 0; m.kept = 0; },
    archive: away('Mail archivé.'), later: away('Il reviendra plus tard.'), trash: away('Mis dans « À supprimer ».'),
    done: (v) => { mails[v].done = 1; toast('C’est noté, retiré de « À faire ».'); },
    keep: (v) => { mails[v].settled = 1; toast('C’est noté, je n’en parlerai plus.'); },
    met: (v) => { mails[v].met = 1; toast('C’est noté, retiré de « À faire ».'); },
    hill: (v) => { s.hill = +v; },
    day: (v) => { s.turn = s.day === +v || (s.day === null && events()[0]?.due[0] === +v) ? s.turn + 1 : 0; s.day = +v; },
    tile: (v) => { s.tile = s.tile === +v ? null : +v; },
    pleat: (v) => { s.pleat = +v; },
    skip: (v) => { mails[v].skip = 1; },
    lists: () => { s.lists = 0; },
    undo: () => { mails[s.undo.id] = s.undo.was; s.toast = null; s.undo = null; },
    look: () => { s.page = 'home'; setLook(LOOKS[(LOOKS.indexOf(look) + 1) % LOOKS.length]); return true; },
    reset: () => reset(),
  };
  root.addEventListener('click', (e) => {
    const b = e.target.closest('[data-a]');
    if (!b) return;
    const { a, v } = b.dataset, was = s.page, typed = e.detail === 0;
    if (actions[a](v) === true) return;
    if (was !== s.page && !['archive', 'later', 'trash'].includes(a)) { s.toast = null; s.undo = null; }
    draw(was === s.page && ['say', 'answer', 'pick', 'done', 'skip', 'lists', 'keep', 'met', 'hill', 'day', 'tile', 'pleat'].includes(a));
    if (typed) { // au clavier, garder la place
      const same = [...root.querySelectorAll('[data-a]')].find((x) => x.dataset.a === a && x.dataset.v === v);
      (same || root.querySelector('button')).focus();
    }
  });
  return { setLook(l) { look = l; s.pick = null; s.toast = null; draw(); } };
})();
