// =====================================================================================================================
// PROVA FINAL: centenas de transferências por segundo, com erros e gente mal-intencionada, e no fim a conta fecha.
//
// O teste do projeto 2 perguntava "é rápido?". Este pergunta primeiro "está CERTO?", e só depois "é rápido?".
//
//   1. setup()     cria PESSOAS usuários com R$ 100 cada (SALDO) e uma loja zerada, e entra com todos
//   2. aquecimento 10 s que não contam no tempo medido (a JVM começa lenta), mas contam no dinheiro
//   3. medicao     TAXA pagamentos por segundo durante DURACAO
//   4. teardown()  soma todo o dinheiro e compara com o do começo
//
// Suba a API de carga antes (veja CargaApplication.java) e rode:
//   k6 run carga/transferir.js                           pagamentos espalhados, 20% deles para a mesma loja
//   k6 run -e LOJA=1 carga/transferir.js                 TODOS para a mesma loja: o pior caso para a trava
//   k6 run -e TAXA=500 carga/transferir.js               mais pagamentos por segundo
// =====================================================================================================================

import http from 'k6/http';
import { check, sleep } from 'k6';
import { Counter, Gauge } from 'k6/metrics';
import exec from 'k6/execution';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const TAXA = Number(__ENV.TAXA || 200);
const DURACAO = __ENV.DURACAO || '30s';
const PESSOAS = Number(__ENV.PESSOAS || 100);
const LOJA = Number(__ENV.LOJA || 0.2); // parte dos pagamentos que vai para a loja: 0.2 = 20%
const SALDO_INICIAL = Number(__ENV.SALDO || 100); // em reais

// ----- O que contamos. Counter só soma; Gauge guarda o último valor. Em CENTAVOS, para o JavaScript não errar a
// soma: nele, 0.1 + 0.2 dá 0.30000000000000004.
const pagos = new Counter('pagos');                             // 201
const recusados = new Counter('recusados');                     // 422: sem saldo, ou o autorizador disse não
const repeticoes = new Counter('repeticoes');                   // vezes em que o cliente tentou de novo após um erro
const semResposta = new Counter('sem_resposta');                // desistiu sem saber se pagou
const roubosBarrados = new Counter('roubos_barrados');          // 403
const confirmadoLoja = new Counter('confirmado_loja_centavos'); // o que os clientes acham que pagaram à loja
const recebidoLoja = new Gauge('recebido_loja_centavos');       // o que a loja recebeu de verdade
const diferenca = new Gauge('diferenca_centavos');              // dinheiro no fim - dinheiro no começo
const extratoErrado = new Gauge('contas_com_extrato_errado');

export const options = {
  scenarios: {
    aquecimento: {
      executor: 'constant-arrival-rate', rate: 50, timeUnit: '1s', duration: '10s',
      preAllocatedVUs: 50, maxVUs: 200, tags: { fase: 'aquecimento' },
    },
    medicao: {
      // Taxa fixa: o k6 manda TAXA por segundo mesmo que a API fique lenta, como clientes de verdade fariam.
      executor: 'constant-arrival-rate', startTime: '10s', rate: TAXA, timeUnit: '1s', duration: DURACAO,
      preAllocatedVUs: 200, maxVUs: 1000, tags: { fase: 'medicao' },
    },
  },
  setupTimeout: '120s',
  teardownTimeout: '120s',
  // Critérios de aprovação. Os de dinheiro não têm tolerância: 1 centavo de diferença reprova.
  thresholds: {
    'diferenca_centavos': ['value==0'],
    'contas_com_extrato_errado': ['value==0'],
    'checks': ['rate==1'],
    'sem_resposta': ['count==0'],
    'http_req_duration{fase:medicao,tipo:transfer}': ['p(95)<500'],
  },
  summaryTrendStats: ['med', 'p(95)', 'p(99)', 'max'],
};

const JSON_HEADER = { 'Content-Type': 'application/json' };

export function setup() {
  const rodada = Date.now(); // e-mails novos a cada rodada: dá para rodar duas vezes sem reiniciar a API
  const contas = [];
  // Só o administrador deposita. Este é criado pela CargaApplication, no banco descartável.
  const administrador = entrar('admin-da-carga@exemplo.com');
  for (let i = 0; i <= PESSOAS; i++) { // a última é a loja
    const loja = i === PESSOAS;
    const email = `carga-${rodada}-${i}@exemplo.com`;
    const cadastro = http.post(`${BASE_URL}/usuarios`, JSON.stringify({
      tipo: loja ? 'LOJISTA' : 'COMUM', nome: loja ? 'Loja' : `Pessoa ${i}`,
      documento: documento(loja), email, senha: 'senha-de-carga',
    }), { headers: JSON_HEADER });
    if (cadastro.status !== 201) {
      exec.test.abort(`O cadastro devolveu ${cadastro.status}: a API de carga está no ar em ${BASE_URL}?`);
    }
    const id = cadastro.json('id');
    const headers = entrar(email);
    if (!loja) {
      const deposito = http.post(`${BASE_URL}/usuarios/${id}/depositos`, JSON.stringify({ valor: SALDO_INICIAL }),
        { headers: administrador });
      if (deposito.status !== 200) exec.test.abort(`O depósito devolveu ${deposito.status}`);
    }
    contas.push({ id, headers });
  }
  return { pessoas: contas.slice(0, PESSOAS), loja: contas[PESSOAS] };
}

// Um cliente fazendo UM pagamento.
export default function (dados) {
  const pagador = sortear(dados.pessoas);

  // 5% tentam gastar o dinheiro de outra pessoa com o próprio token. Tem que dar 403.
  if (Math.random() < 0.05) {
    const vitima = outraPessoa(dados.pessoas, pagador);
    const roubo = transferir(pagador, uuid(), { value: 1, payer: vitima.id, payee: pagador.id });
    check(roubo, { 'roubo dá 403': (r) => r.status === 403 });
    if (roubo.status === 403) roubosBarrados.add(1);
    return;
  }

  const paraLoja = Math.random() < LOJA;
  const recebedor = paraLoja ? dados.loja : outraPessoa(dados.pessoas, pagador);
  const centavos = 1 + Math.floor(Math.random() * 500); // de R$ 0,01 a R$ 5,00
  const pedido = { value: centavos / 100, payer: pagador.id, payee: recebedor.id };
  const chave = uuid(); // uma por PAGAMENTO: as repetições abaixo usam a mesma

  let resposta;
  if (Math.random() < 0.1) {
    // 10% clicam duas vezes: o mesmo pedido, com a mesma chave, ao mesmo tempo.
    const [a, b] = http.batch([parametros(pagador, chave, pedido), parametros(pagador, chave, pedido)]);
    if (a.status === 201 && b.status === 201) {
      check(null, { 'duplo clique é um pagamento só': () => a.json('id') === b.json('id') });
    }
    // Um pode ter sido recusado pelo sorteio do autorizador e o outro não: basta um 201 para estar pago.
    resposta = b.status === 201 ? b : a;
  } else {
    resposta = transferir(pagador, chave, pedido);
  }

  // Não sabe se pagou (erro do servidor ou conexão caída)? Tenta de novo COM A MESMA CHAVE, esperando cada vez mais.
  for (let tentativa = 1; tentativa <= 5 && naoSei(resposta); tentativa++) {
    repeticoes.add(1);
    sleep(0.1 * 2 ** tentativa * (0.5 + Math.random()));
    resposta = transferir(pagador, chave, pedido);
  }

  if (naoSei(resposta)) {
    semResposta.add(1);
    return;
  }
  check(resposta, { 'pagou (201) ou foi recusado (422)': (r) => r.status === 201 || r.status === 422 });
  if (resposta.status === 201) {
    pagos.add(1);
    if (paraLoja) confirmadoLoja.add(centavos);
  } else {
    recusados.add(1);
  }
}

// A HORA DA VERDADE: roda uma vez, depois que todos pararam.
export function teardown(dados) {
  let total = 0;
  let errados = 0;
  for (const conta of [...dados.pessoas, dados.loja]) {
    const saldo = centavosDe(http.get(`${BASE_URL}/usuarios/${conta.id}/conta`, { headers: conta.headers }).json('saldo'));
    // A linha mais nova do extrato diz com quanto a conta ficou. Tem que ser o saldo.
    const linha = http.get(`${BASE_URL}/usuarios/${conta.id}/extrato?tamanho=1`, { headers: conta.headers })
      .json('lancamentos.0');
    const saldoDoExtrato = linha ? centavosDe(linha.saldoDepois) : 0;
    if (saldo !== saldoDoExtrato || saldo < 0) errados++;
    total += saldo;
    if (conta.id === dados.loja.id) recebidoLoja.add(saldo);
  }
  diferenca.add(total - dados.pessoas.length * SALDO_INICIAL * 100);
  extratoErrado.add(errados);
}

export function handleSummary(dados) {
  const valor = (nome, campo) => dados.metrics[nome]?.values?.[campo] ?? 0;
  const reais = (centavos) => `R$ ${(centavos / 100).toFixed(2)}`;
  const tempo = dados.metrics['http_req_duration{fase:medicao,tipo:transfer}'].values;
  const reprovados = Object.entries(dados.metrics)
    .filter(([, m]) => Object.values(m.thresholds || {}).some((t) => !t.ok)).map(([nome]) => nome);
  return {
    stdout: `
===== ${TAXA} pagamentos/s por ${DURACAO}, ${LOJA * 100}% para a mesma loja =====
DINHEIRO
  no começo:                   ${reais(PESSOAS * SALDO_INICIAL * 100)}
  diferença no fim:            ${reais(valor('diferenca_centavos', 'value'))}
  contas com extrato errado:   ${valor('contas_com_extrato_errado', 'value')}
  a loja recebeu:              ${reais(valor('recebido_loja_centavos', 'value'))}
  os clientes dizem que pagou: ${reais(valor('confirmado_loja_centavos', 'count'))}
PEDIDOS
  pagos: ${valor('pagos', 'count')}   recusados (422): ${valor('recusados', 'count')}   roubos barrados (403): ${valor('roubos_barrados', 'count')}
  novas tentativas após erro: ${valor('repeticoes', 'count')}   sem resposta no fim: ${valor('sem_resposta', 'count')}   não disparados: ${valor('dropped_iterations', 'count')}
TEMPO DO POST /transfer (50 ms são do autorizador falso)
  metade até ${tempo.med.toFixed(0)} ms   95% até ${tempo['p(95)'].toFixed(0)} ms   99% até ${tempo['p(99)'].toFixed(0)} ms   pior ${tempo.max.toFixed(0)} ms

${reprovados.length ? 'REPROVADO em: ' + reprovados.join(', ') : 'APROVADO'}
`,
  };
}

// ---------------------------------------------------------------------------------------------------------------- ajuda

// Entra e devolve os headers, já com o token.
function entrar(email) {
  const resposta = http.post(`${BASE_URL}/login`, JSON.stringify({ email, senha: 'senha-de-carga' }),
    { headers: JSON_HEADER });
  if (resposta.status !== 200) {
    exec.test.abort(`O login devolveu ${resposta.status}: a API de carga está no ar em ${BASE_URL}?`);
  }
  return { ...JSON_HEADER, Authorization: `Bearer ${resposta.json('token')}` };
}

function transferir(quem, chave, pedido) {
  return http.request(...Object.values(parametros(quem, chave, pedido)));
}

function parametros(quem, chave, pedido) {
  return {
    method: 'POST',
    url: `${BASE_URL}/transfer`,
    body: JSON.stringify(pedido),
    params: { headers: { ...quem.headers, 'Idempotency-Key': chave }, tags: { tipo: 'transfer' } },
  };
}

// status 0 = nem chegou resposta (conexão caiu ou estourou o tempo).
function naoSei(resposta) {
  return resposta.status === 0 || resposta.status >= 500;
}

function sortear(lista) {
  return lista[Math.floor(Math.random() * lista.length)];
}

function outraPessoa(pessoas, menosEsta) {
  let pessoa;
  do pessoa = sortear(pessoas); while (pessoa.id === menosEsta.id);
  return pessoa;
}

function centavosDe(reais) {
  return Math.round(reais * 100);
}

function uuid() {
  return crypto.randomUUID();
}

// CPF ou CNPJ fictício, com os dois dígitos verificadores certos: a API confere.
function documento(cnpj) {
  let base = '';
  for (let i = 0; i < (cnpj ? 12 : 9); i++) base += Math.floor(Math.random() * 10);
  const digito = (texto) => {
    let soma = 0;
    let peso = 2;
    for (let i = texto.length - 1; i >= 0; i--) {
      soma += Number(texto[i]) * peso;
      peso = cnpj && peso === 9 ? 2 : peso + 1;
    }
    const resto = soma % 11;
    return resto < 2 ? 0 : 11 - resto;
  };
  base += digito(base);
  return base + digito(base);
}
