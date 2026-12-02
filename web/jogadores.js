// Transforma as palavras lidas numa foto de uma lista de participantes em jogadores (camisola e nome).
// Cada palavra vem com o texto e os quatro cantos: [x0,y0, x1,y1, x2,y2, x3,y3], a começar no canto superior esquerdo.
(function (root) {
  'use strict';

  // Linhas de oficiais: não são jogadores
  const OFFICIALS = ['treinador', 'treinadora', 'delegado', 'delegada', 'médico', 'medico', 'fisioterapeuta',
    'massagista', 'dirigente', 'diretor', 'director', 'enfermeiro', 'oficial', 'oficiais', 'árbitro', 'arbitro',
    'árbitros', 'arbitros', 'secretário', 'cronometrista'];
  // Títulos e posições que podem aparecer ao lado do nome
  const IGNORED = ['nome', 'nomes', 'número', 'numero', 'num', 'nº', 'n.º', 'camisola', 'atleta', 'atletas', 'jogador',
    'jogadores', 'jogadora', 'jogadoras', 'participante', 'participantes', 'lista', 'licença', 'licenca', 'cipa', 'equipa',
    'equipas', 'golo', 'golos', 'amarelo', 'vermelho', 'azul', 'exclusão', 'exclusões', 'exclusao', 'cartão',
    'cartões', 'cartao', 'suplente', 'suplentes', 'titular', 'titulares', 'capitão', 'capitã', 'capitao', 'gr',
    'g.r', 'g.r.', 'guarda-redes', 'guarda', 'redes', 'pivô', 'pivot', 'pivo', 'ponta', 'lateral', 'central',
    'extremo', 'universal', 'esquerdo', 'esquerda', 'direito', 'direita', 'posição', 'posicao', 'visitado',
    'visitante', 'min', 'total', '(c)', '(gr)', 'jogo', 'ficha'];
  const PARTICLES = ['de', 'da', 'do', 'das', 'dos', 'e', 'del', 'van', 'von', 'di'];

  const median = (list) => {
    if (!list.length) return 0;
    const sorted = list.slice().sort((a, b) => a - b);
    return sorted[Math.floor(sorted.length / 2)];
  };

  // Endireita a imagem: mede a inclinação das palavras compridas e roda tudo ao contrário
  function straighten(words) {
    const angles = [];
    words.forEach(w => {
      const p = w.points;
      const dx = p[2] - p[0];
      const dy = p[3] - p[1];
      if (w.text.length >= 3 && Math.hypot(dx, dy) > Math.hypot(p[6] - p[0], p[7] - p[1])) {
        angles.push(Math.atan2(dy, dx));
      }
    });
    const angle = median(angles);
    const cos = Math.cos(-angle);
    const sin = Math.sin(-angle);
    return words.map(w => {
      const xs = [];
      const ys = [];
      for (let i = 0; i < 8; i += 2) {
        xs.push(w.points[i] * cos - w.points[i + 1] * sin);
        ys.push(w.points[i] * sin + w.points[i + 1] * cos);
      }
      const x0 = Math.min(...xs);
      const x1 = Math.max(...xs);
      const y0 = Math.min(...ys);
      const y1 = Math.max(...ys);
      return { text: String(w.text).trim(), x0, x1, cy: (y0 + y1) / 2, h: Math.max(1, y1 - y0) };
    }).filter(w => w.text);
  }

  // "7.João" ou "12-Rui" vêm por vezes numa só palavra
  function splitGlued(word) {
    const m = word.text.match(/^[#]?(\d{1,2})[.\-)|:]?(\p{L}{2,}.*)$/u);
    if (!m || /^(º|o\b)/i.test(m[2])) return [word];
    const cut = word.x0 + (word.x1 - word.x0) * (word.text.length - m[2].length) / word.text.length;
    return [
      Object.assign({}, word, { text: m[1], x1: cut }),
      Object.assign({}, word, { text: m[2], x0: cut })
    ];
  }

  function shirtNumber(text) {
    let t = text.replace(/^(n\.?[ºo°]\.?|#)/i, '').replace(/^[([|]+/, '').replace(/[.\-)\]|:,]+$/, '');
    // A leitura troca por vezes 0 por O e 1 por I ou l
    if (/^[0-9OoIl]{1,2}$/.test(t) && /\d/.test(t)) t = t.replace(/[Oo]/g, '0').replace(/[Il]/g, '1');
    if (!/^\d{1,2}$/.test(t)) return null;
    const n = Number(t);
    return n >= 1 && n <= 99 ? String(n) : null;
  }

  function classify(word) {
    // O leitor troca por vezes 0 por O e 1 por l/I nos anos (2O10, 2OO9)
    const digits = word.text.replace(/[Oo]/g, '0').replace(/[lI|]/g, '1');
    if (/^(19|20)\d{2}$/.test(digits) && /\d.*\d/.test(word.text)) return Object.assign(word, { kind: 'year' });
    const number = shirtNumber(word.text);
    if (number !== null) return Object.assign(word, { kind: 'number', number });
    const lower = word.text.toLowerCase().replace(/[,;:]+$/, '');
    if (OFFICIALS.includes(lower)) return Object.assign(word, { kind: 'official' });
    if (IGNORED.includes(lower) || IGNORED.includes(lower.replace(/\.$/, ''))) return Object.assign(word, { kind: 'other' });
    const clean = word.text.replace(/^[|([]+|[|)\]*]+$/g, '');
    if (/^\p{L}[\p{L}'’.\-]*,?$/u.test(clean)) return Object.assign(word, { kind: 'name', text: clean });
    return Object.assign(word, { kind: 'other' });
  }

  function toRows(words) {
    const rows = [];
    words.slice().sort((a, b) => a.cy - b.cy).forEach(w => {
      let best = null;
      rows.forEach(row => {
        const distance = Math.abs(row.cy - w.cy);
        if (distance < 0.6 * Math.min(row.h, w.h) && (!best || distance < Math.abs(best.cy - w.cy))) best = row;
      });
      if (!best) {
        rows.push({ cy: w.cy, h: w.h, words: [w] });
        return;
      }
      best.words.push(w);
      best.cy += (w.cy - best.cy) / best.words.length;
      best.h += (w.h - best.h) / best.words.length;
    });
    rows.forEach(row => row.words.sort((a, b) => a.x0 - b.x0));
    return rows;
  }

  // Junta as palavras seguidas de uma linha em nomes e dá a cada nome o número mais próximo
  function readRow(row) {
    const groups = [];
    const numbers = [];
    let current = null;
    row.words.forEach(w => {
      if (w.kind === 'number') {
        numbers.push(w);
        current = null;
      } else if (w.kind === 'name') {
        if (current && w.x0 - current.x1 > 3 * row.h) current = null;
        if (!current) {
          current = { words: [], x0: w.x0, x1: w.x1, cy: row.cy, h: row.h, number: null };
          groups.push(current);
        }
        current.words.push(w.text);
        current.x1 = w.x1;
      }
    });
    // Letras soltas não são nomes
    const names = groups.filter(g => g.words.some(t => t.replace(/[^\p{L}]/gu, '').length >= 2));
    // Primeiro o número antes de cada nome; só depois, para quem ficou sem ele, o número a seguir
    const claim = (side) => names.forEach((group, i) => {
      if (group.number !== null) return;
      const from = i ? names[i - 1].x1 : -Infinity;
      const to = i + 1 < names.length ? names[i + 1].x0 : Infinity;
      const near = numbers.filter(n => !n.used && (side === 'before'
        ? n.x0 >= from - 1 && n.x1 <= group.x0 + 1
        : n.x0 >= group.x1 - 1 && n.x1 <= to + 1));
      const chosen = side === 'before' ? near[near.length - 1] : near[0];
      if (chosen) {
        chosen.used = true;
        group.number = chosen.number;
      }
    });
    claim('before');
    claim('after');
    return { names, loose: numbers.filter(n => !n.used).map(n => Object.assign(n, { rowCy: row.cy })) };
  }

  function formatName(words) {
    let text = words.join(' ').replace(/\s+/g, ' ').trim();
    const comma = text.match(/^([^,]+),\s*(.+)$/); // "Silva, João"
    if (comma) text = comma[2] + ' ' + comma[1];
    text = text.replace(/[,;:\-]+$/g, '').replace(/,/g, '').trim();
    const shouting = text === text.toLocaleUpperCase('pt') || text === text.toLocaleLowerCase('pt');
    if (shouting) {
      text = text.toLocaleLowerCase('pt').split(' ').map((part, i) => {
        if (i && PARTICLES.includes(part)) return part;
        return part.replace(/(^|[-'’])(\p{L})/gu, (m, sep, letter) => sep + letter.toLocaleUpperCase('pt'));
      }).join(' ');
    }
    return text.slice(0, 60);
  }

  // Listas sem número de camisola (nome e ano de nascimento por baixo, até em duas linhas): jogadores sem número
  function namesWithYears(rows) {
    const isYear = r => r.words.some(w => w.kind === 'year');
    const years = rows.filter(r => isYear(r) && !r.words.some(w => w.kind === 'name' && w.text.length >= 3));
    if (years.length < 2) return [];
    const ref = median(years.map(r => r.words[0].x0));
    const sorted = rows.slice().sort((a, b) => a.cy - b.cy);
    const players = [];
    sorted.forEach((row, i) => {
      if (!years.includes(row)) return;
      const parts = [];
      let below = row;
      for (let j = i - 1; j >= 0; j--) {
        const r = sorted[j];
        const names = r.words.filter(w => w.kind === 'name');
        if (isYear(r) || !names.length || below.cy - r.cy > 2.2 * r.h || Math.abs(names[0].x0 - ref) > 1.5 * r.h) break;
        parts.unshift(names.map(w => w.text).join(' '));
        below = r;
      }
      if (parts.length) players.push({ number: '', name: formatName(parts.join(' ').split(' ')), column: 0 });
    });
    // Última jogadora da imagem com o ano cortado: nomes alinhados por baixo do último ano
    const last = sorted.indexOf(years[years.length - 1]);
    const tail = [];
    let above = sorted[last];
    for (let j = last + 1; j < sorted.length; j++) {
      const r = sorted[j];
      const names = r.words.filter(w => w.kind === 'name');
      if (isYear(r) || !names.length || r.cy - above.cy > 3.6 * r.h || Math.abs(names[0].x0 - ref) > 1.5 * r.h) break;
      tail.push(names.map(w => w.text).join(' '));
      above = r;
    }
    if (tail.length && tail.join(' ').split(' ').length >= 2) players.push({ number: '', name: formatName(tail.join(' ').split(' ')), column: 0 });
    return players;
  }

  // Devolve { players: [{ number, name, column }], columns: 1 ou 2 }
  function parse(rawWords) {
    const words = straighten((rawWords || []).filter(w => w && w.points && w.points.length >= 8 && w.text))
      .flatMap(splitGlued).map(classify);
    if (!words.length) return { players: [], columns: 1 };
    // Fotografias e símbolos lidos como "números" têm uma altura fora do normal
    const typical = median(words.map(w => w.h));
    for (let i = words.length - 1; i >= 0; i--) if (words[i].h > 1.8 * typical) words.splice(i, 1);

    const groups = [];
    const loose = [];
    const allRows = toRows(words);
    allRows.forEach(row => {
      if (row.words.some(w => w.kind === 'official')) return;
      const read = readRow(row);
      groups.push(...read.names);
      loose.push(...read.loose);
    });

    // Número um pouco acima ou abaixo do nome (por exemplo, ao lado do nome e da posição)
    loose.forEach(n => {
      let best = null;
      groups.forEach(g => {
        const dy = Math.abs(g.cy - n.cy);
        const gap = g.x0 - n.x1;
        if (g.number === null && dy < 1.7 * g.h && gap > -g.h && gap < 7 * g.h &&
            (!best || dy < Math.abs(best.cy - n.cy))) best = g;
      });
      if (best) best.number = n.number;
    });

    const numbered = groups.filter(g => g.number !== null);
    // Poucos números (por exemplo, a percentagem da bateria) e vários nomes com ano: é uma lista sem camisolas
    const byYear = numbered.length < 3 ? namesWithYears(allRows) : [];
    if (!numbered.length || byYear.length >= 3) {
      const seenNames = new Set();
      return {
        players: (byYear.length ? byYear : namesWithYears(allRows)).filter(p => p.name && !seenNames.has(p.name.toLowerCase()) && seenNames.add(p.name.toLowerCase())),
        columns: 1
      };
    }

    // Nomes completos no meio da lista cujo número não foi lido: entram sem número, para completar à mão
    const top = Math.min(...numbered.map(g => g.cy));
    const bottom = Math.max(...numbered.map(g => g.cy));
    const unnumbered = groups.filter(g => g.number === null && g.cy > top && g.cy < bottom &&
      g.words.length >= 2 && g.words.every(t => PARTICLES.includes(t.toLowerCase()) || /^\p{Lu}/u.test(t)) &&
      numbered.some(n => Math.abs(n.x0 - g.x0) < 2 * g.h));
    const found = numbered.concat(unnumbered);

    // Duas listas lado a lado (uma por equipa)
    const span = Math.max(...words.map(w => w.x1)) - Math.min(...words.map(w => w.x0));
    const centre = g => (g.x0 + g.x1) / 2;
    const centres = numbered.map(centre).sort((a, b) => a - b);
    let split = null;
    let widest = 0.25 * span;
    for (let i = 3; i <= centres.length - 3; i++) {
      const gap = centres[i] - centres[i - 1];
      if (gap > widest) {
        widest = gap;
        split = (centres[i] + centres[i - 1]) / 2;
      }
    }

    const seen = new Set();
    const players = found
      .map(g => ({
        number: g.number || '',
        name: formatName(g.words),
        column: split !== null && centre(g) > split ? 1 : 0,
        y: g.cy
      }))
      .sort((a, b) => a.column - b.column || a.y - b.y)
      .filter(p => {
        const key = p.column + '|' + p.number + '|' + p.name.toLowerCase();
        if (!p.name || seen.has(key)) return false;
        seen.add(key);
        return true;
      })
      .map(({ number, name, column }) => ({ number, name, column }));
    return { players, columns: split === null ? 1 : 2 };
  }

  const api = { parse };
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  else root.RosterParser = api;
})(typeof window !== 'undefined' ? window : globalThis);
