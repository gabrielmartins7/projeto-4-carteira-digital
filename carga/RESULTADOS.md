# Prova final: carga com o dinheiro conferido no centavo

A pergunta principal não é "é rápido?", e sim **"está certo?"**. O script [`transferir.js`](transferir.js) soma todo o dinheiro antes e depois. Um centavo de diferença reprova.

## Está certo?

200 pagamentos por segundo durante 30 segundos, com 10 segundos de aquecimento, 100 pessoas com R$ 100 cada e uma loja que recebe 20% dos pagamentos.

| | Normal | Banco derrubando as conexões 3 vezes | Sem a trava (de propósito, 15 s) |
|---|---|---|---|
| Diferença no total | **R$ 0,00** | **R$ 0,00** | **−R$ 297,17** |
| A loja recebeu | R$ 3.109,46 | R$ 2.866,40 | R$ 1.356,49 |
| Os clientes dizem que pagaram à loja | R$ 3.109,46 | R$ 2.866,40 | R$ 1.681,13 |
| Pagamentos aceitos | 5.986 | 5.947 | 3.204 |
| Resultado | aprovado | aprovado | **reprovado** |

A terceira coluna é a prova da prova: um teste que nunca reprova não garante nada.

Durante a carga, os clientes simulados também erram e abusam:

- 5% tentam pagar com o dinheiro de outra pessoa: todos receberam `403`.
- 10% clicam duas vezes: nenhum pagou em dobro.
- Quem recebe erro 5xx tenta de novo com a mesma `Idempotency-Key`: ninguém ficou sem resposta.

## É rápido?

20 segundos por rodada, R$ 1.000 por pessoa. Dos tempos abaixo, 50 ms são do autorizador falso.

| Pedido | Para a mesma loja | Aceitos no total | Metade até | 95% até |
|---|---|---|---|---|
| 200/s (30 s, R$ 100 por pessoa) | 20% | 5.986 | 63 ms | **70 ms** |
| 500/s | 20% | 8.859 | 806 ms | 1.235 ms |
| 1.000/s | 20% | 9.615 | 2.008 ms | 2.453 ms |
| 200/s | 100% | 4.020 | 1.427 ms | 1.817 ms |
| 500/s | 100% | 4.335 | 5.692 ms | 6.734 ms |

- **Dá conta com folga de 200/s espalhados.** Acima de uns 450/s, os pedidos se acumulam: a vazão quase não cresce, e o tempo de espera dispara.
- **Uma loja só aguenta uns 200/s.** Cada pagamento tranca a conta dela, então eles passam um por vez. É o preço da trava. A saída seria o `UPDATE` atômico ou dividir o saldo da loja em várias linhas.
- **Aumentar o pool não resolveu.** Com 800/s por 15 s e o pool indo de 10 para 30 conexões, os aceitos foram de 5.623 para 5.319 (nenhum para a loja) e de 3.107 para 3.552 (todos para a loja). A causa do limite espalhado ainda não foi investigada.
- **Mesmo muito além do limite, a diferença foi R$ 0,00 em todas as rodadas com a trava.**

## O que a carga encontrou

> Medido em 26/12/2026, quando a carteira ainda enviava os avisos. Hoje quem envia é o [serviço de notificações](https://github.com/gabrielmartins7/projeto-5-notificacoes-filas), e os dois itens abaixo ficaram no passado.

- **Um defeito, corrigido.** A fila de avisos enchia, e cada aviso descartado escrevia 24 KB de erro: 49 MB de log em 25 segundos. Agora é uma linha.
- **Um limite, mantido.** A 200 pagamentos por segundo, cerca de 9 em cada 10 avisos são descartados: são 4 threads, e cada aviso que falha ocupa uma delas enquanto espera para tentar de novo. O dinheiro não é afetado. A solução é uma fila de verdade, fora da memória da API.

## Limitações

Uma rodada por cenário, com API, banco e k6 na mesma máquina. Os serviços externos são falsos: o autorizador demora 50 ms, nega 4% e falha em 1%. Os do desafio são públicos e não podem receber carga. Valem a comparação e a ordem de grandeza, não o número exato.

## Como reproduzir

```powershell
# Terminal 1: a API com banco descartável e serviços falsos (desligue a normal antes; usam a mesma porta)
.\mvnw.cmd spring-boot:test-run "-Dspring-boot.run.main-class=io.github.gabrielmartins7.carteira.CargaApplication"

# Terminal 2: a carga
k6 run carga/transferir.js
k6 run -e TAXA=500 -e SALDO=1000 -e DURACAO=20s carga/transferir.js
k6 run -e TAXA=200 -e SALDO=1000 -e DURACAO=20s -e LOJA=1 carga/transferir.js

# Terminal 3, no meio da carga: derruba todas as conexões do banco descartável
$db = docker ps -q --filter label=org.testcontainers=true --filter ancestor=postgres:18
docker exec $db psql -U test -d test -c "select count(pg_terminate_backend(pid)) from pg_stat_activity where backend_type='client backend' and pid<>pg_backend_pid()"

# Depois: a conferência no próprio banco. O certo é 0 linhas
docker cp exemplos/conferencia.sql "${db}:/tmp/conferencia.sql"
docker exec $db psql -U test -d test -f /tmp/conferencia.sql
```
