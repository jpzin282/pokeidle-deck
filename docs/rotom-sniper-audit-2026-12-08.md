# Auditoria técnica do Rotom Sniper e compatibilidade com PokeIdle Deck

**Data da auditoria:** 2026-12-08  
**Escopo:** cópia pública do Rotom Sniper incluída no projeto PokeIdle Multi, metadados das lojas, regras atuais do PokeIdle e compatibilidade com GeckoView 161.  
**Limite importante:** a cópia de código que pôde ser inspecionada declara versão 1.5.6. O Chrome Web Store e catálogos públicos apresentaram versões divergentes conforme cache (1.5.6, 1.5.9 e uma captura recente 1.5.10). Não foi possível obter e verificar o pacote CRX atual da loja. Portanto, os achados de código abaixo são comprovados para a cópia 1.5.6, não uma certificação do binário mais recente.

## 1. Identidade e proveniência

- **Rotom Sniper – Assistente PokéIdle** é a extensão de mercado publicada na Chrome Web Store pelo identificador de desenvolvedor `itwxxjurge`, ID de extensão `olccbpdjdkbfgondiiaicmlifhbcggmk`.
- A listagem da loja declara permissões `storage` e `tabs`, acesso a `https://pokeidle.io/*` e informa que o desenvolvedor não coleta nem usa dados.
- O repositório público `robertcristianoo/multi-pokeidle-io` contém uma cópia integrada em `extensions/rotom-sniper/`, com manifest versão 1.5.6. O README do PokeIdle Multi chama o Rotom de extensão oficial, mas esse repositório é um projeto integrador, não o repositório upstream identificado do publicador da Chrome Web Store.
- A listagem Firefox encontrada é versão 1.5.2, publicada por outro nome de desenvolvedor (`guisandroni`) e declara coleta necessária de atividade e conteúdo de sites. Não tratei essa listagem como o mesmo pacote da Chrome Web Store nem usei a política dela para inferir o comportamento do CRX.
- Há ainda um produto diferente: **PokeIdle Helper**, no repositório `murilopapa/PokeidleAutomation`. O site do jogo menciona nos Termos uma extensão de automação do PokeIdle disponível no Discord. O Helper implementa compra de consumíveis via `shop.buy` e troca de hunt via `hunt.select`; ele não é o mesmo produto que o Rotom Sniper de mercado.

## 2. Arquitetura da cópia Rotom Sniper 1.5.6

| Arquivo | Função observada |
| --- | --- |
| `manifest.json` | Manifest V3; permissões `storage`, `tabs`; host `https://pokeidle.io/*`; background service worker; content script em `document_start`; recursos web-accessible `items_db.js` e `injected.js`. |
| `background.js` | Abre o Cockpit em janela popup; tenta localizar janela existente; fallback para aba. |
| `content_script.js` | Injeta `items_db.js` e `injected.js`; lê e grava configurações, regras, logs, saldos e catálogo em `chrome.storage.local`; faz ponte com mensagens da página. |
| `injected.js` | Substitui/intercepta WebSocket; interpreta pacotes do jogo; varre o Mercado; avalia regras; envia compras; mostra HUD; gerencia anúncios. |
| `cockpit.html/js` | Interface de regras, radar global, logs, catálogo do RMT, ofertas, anúncios próprios e ações manuais. |
| `items_db.js` | Base de nomes, categorias e ícones de itens usada pelo Cockpit. |

### Capacidades do motor

- Regras personalizadas para comprar itens e Pokémon por ID/nome, com teto de preço em Coins ou Gemas.
- Radar global para Shiny, Potência 5 (P5) e nota mínima.
- Opção para ignorar variantes Outland.
- Limite de slots: 5 no Basic e 15 no VIP; a interface limita regras e filtros globais por slots.
- Limite de quantidade: Basic limita cada regra a até 20 unidades; VIP pode usar quantidade configurada ou modo infinito, conforme a regra.
- Varredura do Mercado aproximadamente a cada 3 segundos. Para Pokémon alterna consultas por recentes, menor preço em Coins e menor preço em Gemas.
- Usa pacotes observados do jogo: `market.itens`, `market.listar`, `market.item`, `market.comprar`, `market.meus`, `market.cancelar` e `market.criar`.
- Também funciona como gerenciador manual do Mercado: consulta ofertas, compra manualmente, lista itens/Pokémon e cancela anúncios.

### Fluxo de compra observado

1. Recebe anúncios em pacotes `market`.
2. Descarta histórico, anúncios fechados ou já vendidos.
3. Compara item/Pokémon com regras e limites de preço.
4. Calcula quantidade conforme estoque do anúncio, regra, slots, plano Basic/VIP e saldo.
5. Se o anúncio estiver em retenção, agenda tentativa após a liberação.
6. Envia `{ t: "market.comprar", id, qtd, preco, moeda }`.
7. Aguarda evento `marketComprado`; em caso de ausência de confirmação, envia reforços temporizados.
8. Registra tentativa, logs e saldos localmente.

## 3. Segurança e privacidade — achados no código 1.5.6

### Escopo de permissões

O manifest revisado é relativamente restrito: armazenamento local, leitura/consulta de abas e acesso ao domínio do jogo. O código revisado não pede senha da conta, cookies, identidade Google/Discord nem token de autenticação.

O armazenamento local contém regras, configuração, estado de ativação, logs, saldo, status VIP, anúncios próprios, catálogo, nomes de itens e ofertas. Isso é coerente com o Cockpit e não equivale, por si só, a enviar esses dados ao publicador.

No código 1.5.6 revisado, as requisições de dados encontradas são para o próprio PokeIdle (incluindo `/assets/items.json` e o WebSocket do jogo). O Cockpit também carrega imagens de sprites do PokeAPI. Não encontrei endpoint de telemetria de terceiros nesse conjunto de arquivos. Isso não certifica o pacote atual 1.5.10, que não foi obtido para análise.

### Achados que merecem correção

**A. Ponte `window.postMessage` sem autenticação — risco alto**

O content script aceita mensagens da página verificando `event.source === window` e uma string como `source: "ROTOM_POPUP"` ou `"ROTOM_SNIPER"`. O script injetado usa a mesma verificação para aceitar comandos como ativar/desativar, atualizar regras, comprar oferta manualmente, cancelar anúncio e criar anúncio.

Essas strings não autenticam o emissor: qualquer JavaScript executado na mesma página pode produzir um `window.postMessage` com os mesmos campos. A origem do evento também não é validada por uma credencial que a página não possa observar. Uma página comprometida ou script de terceiro poderia tentar forjar comandos e também poluir dados armazenados pela extensão.

**Recomendação:** não tratar a ponte da página como fonte confiável de autorização. Validar regras, IDs, preços, moeda, limites e estado de ativação fora do mundo da página; usar mensagens nativas do GeckoView com o `sender.session` para decisões privilegiadas; restringir a ponte de página a eventos de leitura sempre que possível.

**B. Interceptação global do WebSocket — risco alto de interferência**

A cópia substitui `window.WebSocket` e altera `WebSocket.prototype.send` e `addEventListener`. Cada instância interceptada pode tornar-se `activeWebSocket`; não há filtro consistente pelo URL do socket antes de selecioná-lo. Se outro socket for criado depois do socket do jogo, o motor pode passar a enviar pacotes ao socket errado.

A abordagem também colide com qualquer outra extensão que substitua o mesmo construtor/protótipo. Isso é especialmente relevante no PokeIdle Deck, que já tem seu próprio hook WebSocket para reposição automática.

**Recomendação:** manter um único interceptor compartilhado, filtrar o socket pelo host e pelo handshake `welcome`, e distribuir eventos para módulos de reposição e Snipe sem substituir o construtor várias vezes.

**C. Correlação frágil de compras simultâneas — risco alto de confirmação/retry incorreto**

O motor guarda apenas um `sniperState.lastBuyAttempt` global. O evento `marketComprado` marca como confirmada a oferta desse ponteiro, sem uma correlação independente por cada compra. Se várias compras estiverem em voo, uma confirmação pode ser atribuída à última tentativa, não necessariamente à compra que a originou. Isso pode deixar outra oferta sem confirmação e manter reforços ativos para uma compra já concluída.

**Recomendação:** manter mapa de pedidos pendentes por ID da oferta, correlacionar resposta do servidor com o identificador correto quando disponível e não repetir uma compra sem idempotência/estado suficiente.

**D. Reforços múltiplos durante retenção do Mercado — risco de duplicidade**

A cópia agenda uma primeira compra após a retenção e mais dois reforços em aproximadamente 700 ms e 1.500 ms se não viu confirmação. Os comentários do código descrevem a primeira tentativa como garantida logo após liberação.

Os Termos atuais do jogo dizem que solicitações recebidas nos primeiros 3 segundos após o fim da retenção entram em sorteio, e cada uma é tentada em instante aleatório entre 3 e 4 segundos. Logo, o comportamento não é uma garantia determinística de comprar em +100 ms; os reforços podem ser solicitações redundantes durante a janela de sorteio. O efeito exato depende da deduplicação do servidor, que não foi inspecionada.

**Recomendação:** não replicar essa estratégia de retry automaticamente. Respeitar a janela descrita nos Termos, aguardar confirmação/recusa do servidor e evitar pedidos repetidos sem comprovar idempotência.

**E. Potencial DOM-XSS no Cockpit — risco médio, depende da controlabilidade dos dados**

Alguns templates de `innerHTML` interpolam valores dinâmicos como vendedor, nome de item, tipo e campos de anúncio sem escape uniforme. Em outros pontos existe uma função de escape, portanto a proteção não é consistente. A exploração depende de um desses campos aceitar conteúdo controlado por jogador/servidor; isso não foi demonstrado.

**Recomendação:** usar `textContent` e criação de nós para todos os valores dinâmicos; quando HTML for inevitável, escapar texto e validar URLs de imagem por allowlist.

**F. Compra manual em Gemas pode ser bloqueada por configuração de Snipe**

O caminho `BUY_MANUAL_OFFER` chama `executeBuyOrder` sem ID de regra. Para moeda Gemas, a validação de teto recorre à configuração global do radar; com os tetos globais de Gemas em zero, a compra manual é descartada mesmo que o jogador tenha escolhido conscientemente a oferta no Cockpit.

**Recomendação:** separar validação de compra manual (confirmação explícita, saldo e preço da oferta) da política de auto-Snipe (tetos das regras).

## 4. Compatibilidade com o PokeIdle Deck / GeckoView 161

**Não é seguro carregar o pacote Chrome original sem adaptação.**

- A cópia usa Manifest V3 com `background.service_worker` apenas. A documentação MDN consultada informa que Firefox não suporta `background.service_worker`; para MV3 cross-browser é necessário fornecer também `background.scripts`/event page. GeckoView é baseado em Gecko, não no runtime de extensões Chromium.
- O manifest 1.5.6 também não declara `browser_specific_settings.gecko.id`. A documentação GeckoView exige ID e versão para extensões embutidas; portanto, o manifest precisa de adaptação antes de `ensureBuiltIn`.
- O `background.js` depende de `chrome.action`, `chrome.windows` e `chrome.tabs` para abrir o Cockpit. O PokeIdle Deck não tem toolbar de navegador nem janelas de extensão Chrome. O Cockpit precisa ser adaptado para tela nativa Compose ou fluxo de UI controlado pelo app.
- GeckoView instala a extensão no nível de `GeckoRuntime`, enquanto as quatro contas do Deck são `GeckoSession` distintas no mesmo runtime. `storage.local` da extensão não é automaticamente isolado por sessão/conta. A configuração e os logs do Rotom não podem ser simplesmente compartilhados sem namespace por conta.
- A documentação GeckoView oferece `runtime.sendNativeMessage`, `runtime.connectNative` e `SessionController.setMessageDelegate`. Para mensagens de content script, `sender.session` identifica a `GeckoSession` de origem. Isso permite associar comandos/eventos à conta certa e manter configurações no Room por conta.
- O app já possui um hook WebSocket para o Restock. Carregar o `injected.js` do Rotom sem coordenação pode sobrescrever o hook existente e quebrar ambos os sistemas.

### Arquitetura recomendada

1. **Um único GameSocketBridge por GeckoSession:** identifica o socket do jogo pelo host e pacote `welcome`; compartilha leitura de estado/mercado com Restock e Snipe.
2. **RotomRulesEngine isolado:** converte regras de item/Pokémon, Shiny/P5/nota e limites de preço em decisões puras, sem executar UI nem gravar diretamente em storage global.
3. **MarketCommandGateway nativo:** valida conta, regra ativa, moeda, preço máximo, saldo, quantidade, limite por hora, cooldown e estado da oferta antes de autorizar `market.comprar`, `market.cancelar` ou `market.criar`.
4. **Persistência Room por conta:** regras, configurações, histórico e pedidos pendentes ficam ligados ao ID da conta/GeckoSession; nada de `chrome.storage.local` compartilhado.
5. **Cockpit Compose:** recria somente as telas necessárias; não tenta simular toolbar, janela popup ou Side Panel do Chrome.
6. **Retry seguro:** correlação por oferta, no máximo uma ordem em voo por oferta, sem reforços cegos dentro da janela de sorteio do Mercado.

## 5. Referência separada: PokeIdle Helper

O repositório público `murilopapa/PokeidleAutomation` descreve o PokeIdle Helper 0.9.6. Ele não é o Rotom Sniper. A sua documentação e código mostram:

- compras de loja via `shop.buy` com `kind: "ball"|"item"`, `id` e `qty`;
- catálogo `catalogoBolas`, `itensCompraveis`, `itensNossos` e `/assets/items.json`;
- regra `min/qty`, teto de ouro por hora e reserva mínima;
- avaliação em intervalo irregular de 3–6 segundos, uma compra por ciclo;
- confirmação por aumento do estoque e pausa da regra por 10 minutos se não confirmar em 15 segundos;
- automação começa desligada.

Isso confirma o formato `shop.buy` usado pelo Restock do Deck. O Restock novo diverge intencionalmente do Helper: Pokébolas e poções só disparam em estoque zero e exigem o lote inteiro configurado; não fazem compra parcial.

## 6. Regras oficiais do jogo

Os Termos do PokeIdle, seção 5, permitem automação no jogo e no Mercado, incluindo a extensão de automação indicada no Discord oficial, desde que não explore falhas, não burle limites e não sobrecarregue o servidor. Os Termos também limitam a quatro contas por pessoa e por rede, e descrevem a janela de sorteio do Mercado após a retenção.

A implementação do Deck deve manter intervalos conservadores, respeitar o limite de quatro contas e evitar retries que gerem tráfego redundante.

## 7. Fontes consultadas

- Chrome Web Store — [Rotom Sniper](https://chromewebstore.google.com/detail/rotom-sniper-assistente-p/olccbpdjdkbfgondiiaicmlifhbcggmk)
- Código público 1.5.6 — [PokeIdle Multi / extensions/rotom-sniper](https://github.com/robertcristianoo/multi-pokeidle-io/tree/main/extensions/rotom-sniper)
- Integração de extensão por sessão — [PokeIdle Multi README](https://github.com/murilopapa/PokeidleAutomation/tree/main/app-multiconta/app)
- Referência separada de compra de consumíveis — [PokeIdle Helper](https://github.com/murilopapa/PokeidleAutomation)
- [Termos oficiais do PokeIdle](https://pokeidle.io/terms)
- [MDN — background scripts e suporte de Manifest V3](https://developer.mozilla.org/en-US/docs/Mozilla/Add-ons/WebExtensions/manifest.json/background)
- [GeckoView — WebExtensions e native messaging](https://firefox-source-docs.mozilla.org/mobile/android/geckoview/consumer/web-extensions.html)
- [GeckoView — WebExtensionController](https://mozilla.github.io/geckoview/javadoc/mozilla-central/org/mozilla/geckoview/WebExtensionController.html)

## 8. Conclusão

A lógica de mercado do Rotom é uma referência funcional rica, mas o pacote Chrome não deve ser embutido sem adaptação. Os riscos prioritários são a ponte `postMessage` sem autenticação, o hook WebSocket global, a correlação de compras concorrentes e os retries durante a janela de sorteio. Para o PokeIdle Deck, a abordagem correta é portar a lógica útil para um motor próprio integrado ao GeckoView e à persistência Room por conta, mantendo um único transporte WebSocket compartilhado com o Restock.

Esta auditoria não afirma que o pacote 1.5.10 atual foi inspecionado nem que os riscos listados foram reproduzidos em runtime. A cópia de código inspecionada é 1.5.6; os pontos dependentes de comportamento real do servidor continuam exigindo teste controlado.
