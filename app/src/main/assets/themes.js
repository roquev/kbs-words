'use strict';
/* Un thème = tissu de l'en-tête, fil brodé, page, bulles.
   [id, nom, sombre, fond, surface, encre, encre douce, en-tête, encre en-tête, fil, accent, encre accent, bulle reçue, encre, bulle envoyée, encre] */
const THEMES = [
 ['velours','Velours KBS',0,'#fbf7f8','#ffffff','#2a0d1b','#77596a','#4a1029','#fff4dc','#e8b02a','#7a1b45','#ffffff','#f0e4ea','#2a0d1b','#5d1536','#fff4dc'],
 ['minuit','Velours de nuit',1,'#1a0810','#2a101c','#f9ebe4','#bf9dab','#32091b','#ffe9b8','#e8b02a','#e8b02a','#32091b','#3a1a29','#f9ebe4','#e8b02a','#32091b'],
 ['lagune','Lagune Ébrié',0,'#f0f8f8','#ffffff','#07292e','#4b6b70','#0a5561','#f2fffd','#ffb454','#0a6a78','#ffffff','#d9ecee','#07292e','#0a6a78','#ffffff'],
 ['bassam','Grand-Bassam',0,'#fff8f3','#ffffff','#3b1711','#80594f','#c4452c','#ffffff','#ffd9a0','#b83c24','#ffffff','#fbe3d9','#3b1711','#b83c24','#ffffff'],
 ['banco','Forêt du Banco',0,'#f4f8ef','#ffffff','#14280f','#566b4e','#1f4d22','#f4ffe9','#b9d94c','#2b6a2f','#ffffff','#deebd2','#14280f','#2b6a2f','#ffffff'],
 ['hibiscus','Hibiscus',0,'#fff5f8','#ffffff','#3a0a1e','#85566a','#c2185b','#ffffff','#ffd1e1','#b01452','#ffffff','#fbdfe9','#3a0a1e','#b01452','#ffffff'],
 ['harmattan','Harmattan',0,'#f6efe2','#fffaf0','#33260f','#705d3c','#8a6428','#fff9ea','#f6dc9d','#7a561d','#ffffff','#eadcbf','#33260f','#7a561d','#fff9ea'],
 ['ivoire','Ivoire pur',0,'#ffffff','#ffffff','#141414','#636363','#ffffff','#141414','#c79414','#141414','#ffffff','#efefee','#141414','#141414','#ffffff'],
 ['cacao','Cacao',1,'#1d120c','#2c1d14','#f8ebdf','#c0a48f','#3f2617','#ffeeda','#e39a54','#e39a54','#2b180c','#40291c','#f8ebdf','#e39a54','#2b180c'],
 ['indigo','Pagne indigo',0,'#f3f4fc','#ffffff','#141a45','#585e88','#25307c','#ffffff','#f29bb2','#2f3d9c','#ffffff','#dfe2f6','#141a45','#2f3d9c','#ffffff'],
 ['neon','Nuit de Treichville',1,'#0d0d10','#1a1a20','#f4f4f6','#a3a3b0','#0d0d10','#ffffff','#ff4fa0','#3df0c5','#04261e','#26262f','#f4f4f6','#3df0c5','#04261e'],
 ['orage','Orage sur Cocody',1,'#151b24','#202936','#eaf0f7','#9fb0c3','#1c2634','#eaf0f7','#7fc4ff','#7fc4ff','#08233a','#2b3747','#eaf0f7','#7fc4ff','#08233a'],
 ['mangue','Mangue mûre',0,'#fffaeb','#ffffff','#3a2200','#7b6038','#ffb31a','#3a2200','#d9381e','#b9341b','#ffffff','#ffecc0','#3a2200','#ffb31a','#3a2200'],
 ['bissap','Bissap',1,'#200a18','#321226','#ffe9f1','#cb9bb1','#5a0d35','#ffe9f1','#ff8fb5','#ff8fb5','#3b0420','#47203a','#ffe9f1','#ff8fb5','#3b0420'],
 ['contraste','Contraste maximal',1,'#000000','#000000','#ffffff','#d6d6d6','#000000','#ffffff','#ffff00','#ffff00','#000000','#2b2b2b','#ffffff','#ffff00','#000000'],
 ['perle','Perle grise',0,'#f4f4f3','#ffffff','#20211f','#62645f','#51544d','#ffffff','#d8dccb','#4a4d46','#ffffff','#e4e5e1','#20211f','#4a4d46','#ffffff']
].map(a => { const k='id name dark bg surface ink muted head headInk thread accent accentInk inB inI outB outI'.split(' '); return Object.fromEntries(k.map((x,i)=>[x,a[i]])); });

const BUBBLES = [['ronde','Ronde'],['goutte','Goutte'],['carree','Carrée'],['cousue','Cousue'],['contour','Contour'],['verre','Relief'],['fil','Au fil'],['pilule','Pilule']];
const WALLS = [['uni','Uni'],['points','Points de croix'],['losange','Losanges'],['tissage','Tissage'],['vagues','Vagues'],['rayures','Rayures'],['degrade','Dégradé'],['photo','Ma photo']];
const FONTS = [['Système','system-ui,Roboto,sans-serif'],['Condensée','"sans-serif-condensed","Roboto Condensed","Arial Narrow",sans-serif'],['Livre','"Noto Serif",Georgia,serif'],['Machine','"Droid Sans Mono",Menlo,monospace'],['Décontractée','casual,"Coming Soon","Comic Sans MS",sans-serif'],['Manuscrite','cursive,"Dancing Script","Snell Roundhand"']];
const ACCENTS = ['','#7a1b45','#a3410e','#1f6b3a','#0a6a78','#2f3d9c','#7b2d8e','#b01452','#4a4d46'];
const KBSTYLES = [['doux','Doux'],['plat','Plat'],['relief','Relief'],['brode','Brodé'],['rond','Rond'],['contour','Contour'],['plein','Plein'],['nuit','Nuit']];

const hex = h => [1,3,5].map(i => parseInt(h.slice(i,i+2),16));
const mix = (a,b,t) => { const x=hex(a),y=hex(b); return '#'+x.map((v,i)=>Math.round(v+(y[i]-v)*t).toString(16).padStart(2,'0')).join(''); };
const alpha = (h,o) => `rgba(${hex(h).join(',')},${o})`;
const themeById = id => THEMES.find(t => t.id===id) || THEMES[0];

function themeVars(t, accent) {
  const v = {...t};
  if (accent && !t.dark) { v.accent=accent; v.accentInk='#ffffff'; v.outB=accent; v.outI='#ffffff'; }
  v.line = mix(v.surface, v.ink, .12); v.soft = mix(v.surface, v.ink, .06);
  v.pat = alpha(v.ink, v.dark ? .07 : .06); v.key = v.dark ? mix(v.surface,'#ffffff',.12) : '#ffffff';
  v.board = v.dark ? mix(v.bg,'#000000',.2) : mix(v.bg, v.ink, .13);
  v.headSoft = alpha(v.headInk, .14);
  return v;
}
function applyVars(el, v) { for (const k in v) if (typeof v[k]==='string') el.style.setProperty('--'+k, v[k]); }
