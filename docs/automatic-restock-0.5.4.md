# Reposição automática de consumíveis — candidato 0.5.4

## Escopo

Implementa reposição por conta de:

- Pokébolas;
- poções de cura;
- revives (mantido porque já havia um controle na tela de ajustes).

A automação é um WebExtension embutido no APK, instalada no GeckoRuntime antes de iniciar a primeira navegação. O content script executa em `MAIN` world em `document_start`, restrito a `https://pokeidle.io/*`, para observar o WebSocket antes de o jogo criar a conexão.

## Protocolo usado

O envio de compra segue o formato observado em implementações públicas do ecossistema PokeIdle:

- Pokébola: `{ t: "shop.buy", kind: "ball", id, qty }`
- Item: `{ t: "shop.buy", kind: "item", id, qty }`

O script não inventa IDs de catálogo. Lê `catalogoBolas`, `itensCompraveis`, `itensNossos` da mensagem `welcome` e `/assets/items.json` do próprio domínio. Seleciona a Pokébola comprável de menor preço, o item da categoria `heal` de menor preço e, para revive, o item da categoria `revive` de menor preço.

## Configuração e segurança

Cada conta tem configuração persistida em `account_config` e armazenamento Gecko isolado pelo `contextId` `acct-{id}`.

Padrões:

| Regra | Estoque mínimo | Quantidade por compra |
| --- | ---: | ---: |
| Pokébolas | 10 | 50 |
| Poções | 5 | 20 |
| Revives | 2 | 5 |

- A chave geral de reposição começa desligada; nenhuma compra é feita até o usuário ativá-la.
- Os controles de Pokébolas, poções e revives podem ser ligados/desligados separadamente.
- A compra usa Coins e respeita a reserva mínima de ouro configurada em Ajustes.
- Só uma compra pode ficar pendente por vez.
- Há intervalo mínimo por regra; a confirmação é feita pelo aumento do inventário.
- Se a compra não for confirmada em 20 segundos, a regra correspondente pausa por 10 minutos.
- Nenhuma compra usa Diamantes, mercado de jogadores ou endpoints privados.
- A migração Room 1→2 adiciona os campos de reposição sem apagar as contas existentes.

## Diagnóstico

Eventos publicados no título da página e recolhidos pelo `ContentDelegate`:

- extensão pronta/configuração recebida;
- WebSocket aberto/fechado;
- catálogo de itens carregado;
- compra enviada/confirmada;
- ouro insuficiente;
- compra não confirmada e regra pausada.

Esses eventos aparecem no relatório de diagnóstico por conta como `restock_event`.

## Referências externas

- [PokeIdle Helper — implementação pública de referência do protocolo de compra](https://github.com/murilopapa/PokeidleAutomation). O formato `shop.buy` é tratado como protocolo observado, não como API oficial documentada.
- [Termos oficiais do PokeIdle, seção 5](https://pokeidle.io/terms): automação é permitida, desde que não explore falhas, burle limites ou sobrecarregue o servidor.

## Validação pendente

O CI comprova compilação, não funcionamento no jogo. Antes de promover ou mesclar esta versão, testar no Redmi 10:

1. instalar 0.5.4 sobre 0.5.3 sem desinstalar nem limpar dados;
2. confirmar que as quatro contas e cookies permanecem;
3. manter a reposição geral desligada e verificar que não ocorre compra;
4. ativar apenas Pokébolas numa conta e conferir inventário, Coins e confirmação;
5. repetir com poções e revives;
6. testar reserva mínima, estoque acima do limite, falta de Coins e falha de confirmação;
7. manter quatro contas conectadas, alternar foco e deixar o app em segundo plano;
8. verificar no diagnóstico se os eventos são atribuídos à conta correta e se não há compras duplicadas.

Não há validação runtime nesta etapa. A automação permanece experimental até esses testes.
