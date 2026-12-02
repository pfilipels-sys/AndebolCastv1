// Testes da interpretação das listas de participantes: node --test tests/
const test = require('node:test');
const assert = require('node:assert');
const { parse } = require('../web/jogadores.js');

// Cria as palavras de uma linha, como as devolve a leitura de texto (opcionalmente numa folha inclinada)
function words(lines, degrees = 0) {
  const a = degrees * Math.PI / 180;
  const turn = (x, y) => [Math.round(x * Math.cos(a) - y * Math.sin(a)), Math.round(x * Math.sin(a) + y * Math.cos(a))];
  return lines.flatMap(([x, y, text, h = 30]) => {
    let at = x;
    return text.split(' ').map(word => {
      const w = word.length * h * 0.55;
      const points = [...turn(at, y), ...turn(at + w, y), ...turn(at + w, y + h), ...turn(at, y + h)];
      at += w + h * 0.4;
      return { text: word, points };
    });
  });
}
const list = (result, column) => result.players
  .filter(p => column === undefined || p.column === column)
  .map(p => `${p.number} ${p.name}`.trim());

const SQUAD = [['1', 'TIAGO FERREIRA LOPES'], ['4', 'RUI MIGUEL SANTOS'], ['7', 'JOÃO PEDRO DA SILVA'],
  ['9', 'ANDRÉ GONÇALVES'], ['11', 'BRUNO ALEXANDRE REIS'], ['88', 'LUÍS CARLOS PINTO']];
const SQUAD_EXPECTED = ['1 Tiago Ferreira Lopes', '4 Rui Miguel Santos', '7 João Pedro da Silva',
  '9 André Gonçalves', '11 Bruno Alexandre Reis', '88 Luís Carlos Pinto'];

for (const degrees of [0, -4, 7]) {
  test(`ficha com licença, golos e oficiais (inclinação ${degrees}°)`, () => {
    const lines = [[60, 20, 'FICHA DE JOGO - LISTA DE PARTICIPANTES'], [60, 90, 'Nº'], [170, 90, 'Licença'], [380, 90, 'Nome'], [1150, 90, 'Golos']];
    SQUAD.forEach(([n, name], i) => {
      const y = 160 + i * 60;
      lines.push([60, y, n], [170, y, String(100000 + i)], [380, y, name], [1150, y, String(i + 2)]);
    });
    lines.push([60, 600, 'Treinador'], [380, 600, 'Manuel Oliveira Dias'], [60, 660, 'Delegado'], [380, 660, 'Sérgio Prata'],
      [60, 720, '01/12/2026 Pavilhão Municipal 15:00']);
    assert.deepStrictEqual(list(parse(words(lines, degrees))), SQUAD_EXPECTED);
  });
}

test('ecrã com o número num círculo, entre o nome e a posição', () => {
  const lines = [[60, 40, 'ABC Braga', 40], [60, 110, 'Jogadores']];
  [['2', 'Pedro Costa', 'Guarda-redes'], ['5', 'Miguel Ângelo Rocha', 'Pivô'], ['10', 'Fábio Teixeira', 'Lateral Esquerdo']]
    .forEach(([n, name, role], i) => {
      const y = 200 + i * 155;
      lines.push([80, y + 32, n, 34], [200, y + 8, name, 34], [200, y + 58, role, 24]);
    });
  assert.deepStrictEqual(list(parse(words(lines))), ['2 Pedro Costa', '5 Miguel Ângelo Rocha', '10 Fábio Teixeira']);
});

test('duas equipas lado a lado ficam em listas separadas', () => {
  const lines = [];
  const away = [['2', 'Pedro Costa'], ['5', 'Miguel Rocha'], ['8', 'Ricardo Almeida'], ['10', 'Fábio Teixeira']];
  away.forEach(([n, name], i) => {
    lines.push([60, 100 + i * 60, SQUAD[i][0]], [150, 100 + i * 60, SQUAD[i][1]]);
    lines.push([950, 100 + i * 60, n], [1050, 100 + i * 60, name]);
  });
  const result = parse(words(lines));
  assert.strictEqual(result.columns, 2);
  assert.deepStrictEqual(list(result, 0), SQUAD_EXPECTED.slice(0, 4));
  assert.deepStrictEqual(list(result, 1), away.map(p => p.join(' ')));
});

test('um número não lido não passa para o jogador ao lado', () => {
  const result = parse(words([[150, 100, 'André Gonçalves'], [950, 100, '10'], [1050, 100, 'Fábio Teixeira'],
    [60, 160, '7'], [150, 160, 'João Silva']]));
  assert.ok(list(result).includes('10 Fábio Teixeira'));
  assert.ok(!list(result).includes('10 André Gonçalves'));
});

test('nome antes do número', () => {
  const lines = [];
  SQUAD.forEach(([n, name], i) => lines.push([60, 40 + i * 60, name], [900, 40 + i * 60, n]));
  assert.deepStrictEqual(list(parse(words(lines))), SQUAD_EXPECTED);
});

test('número colado ao nome, apelido primeiro e marcas de capitão', () => {
  assert.deepStrictEqual(list(parse(words([[60, 40, '7.João Silva (C)'], [60, 100, '12 SOUSA, MARTIM GR'], [60, 160, '#l8 Rui Reis']]))),
    ['7 João Silva', '12 Martim Sousa', '18 Rui Reis']);
});

test('jogador com o número por ler entra sem número', () => {
  assert.deepStrictEqual(list(parse(words([[60, 40, '1'], [150, 40, 'Tiago Lopes'], [150, 100, 'Rui Santos'], [60, 160, '7'], [150, 160, 'João Silva']]))),
    ['1 Tiago Lopes', 'Rui Santos', '7 João Silva']);
});

test('imagem sem jogadores', () => {
  assert.deepStrictEqual(parse(words([[60, 40, 'Pavilhão Municipal'], [60, 100, 'Entrada livre']])).players, []);
  assert.deepStrictEqual(parse([]).players, []);
});

test('aplicação da federação: nome e ano, com nomes em duas linhas e ecrãs que se repetem', () => {
  const entries = [['Ana Catarina Rodrigues Santos', null, '2009'], ['Beatriz Oliveira Ferreira Rodrigues', 'Goncalves', '2010'],
    ['Diana Silva Pimentel', null, '2012']];
  const lines = [[208, 160, 'Clube Andebol S. Felix Ma…', 50], [47, 780, 'Jogadores Jogos', 40], [47, 910, 'Jogadores (11)', 40]];
  let y = 1010;
  entries.forEach(([first, second, year]) => {
    lines.push([208, y, first, 44]);
    if (second) { y += 69; lines.push([208, y, second, 44]); }
    y += 62; lines.push([208, y, year, 40]);
    y += 130;
  });
  assert.deepStrictEqual(list(parse(words(lines))),
    ['Ana Catarina Rodrigues Santos', 'Beatriz Oliveira Ferreira Rodrigues Goncalves', 'Diana Silva Pimentel']);
});

test('aplicação da federação: ano mal lido (2O10) e última jogadora com o ano cortado', () => {
  const lines = [[208, 160, 'Clube Andebol', 50], [47, 910, 'Jogadores (3)', 40],
    [208, 1010, 'Ana Santos Silva', 44], [208, 1072, '2O09', 40],
    [208, 1202, 'Rita Costa Lopes', 44], [208, 1264, '2010', 40],
    [208, 1394, 'Marta Reis Pinto', 44]];
  assert.deepStrictEqual(list(parse(words(lines))), ['Ana Santos Silva', 'Rita Costa Lopes', 'Marta Reis Pinto']);
});
