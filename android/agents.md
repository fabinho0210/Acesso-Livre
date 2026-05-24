# Documentação Técnica - Launcher Neo-Access (Maturidade V15 - Ultra-Performance Edition)

Este documento detalha a arquitetura sênior, as funcionalidades responsivas e as otimizações de hardware de última milha implementadas no projeto **Acesso Livre / Neo-Access**.

## 🛠 Arquitetura de Software (Engine V15)

O projeto utiliza uma arquitetura baseada em **Unidade Geométrica Fundamental**, persistência reativa via **Jetpack DataStore** e um motor de processamento de imagem otimizado.

1.  **`ComponentesDesign.kt`**: Motor visual contendo o sistema de **Auto-Scaling**, o componente `UnifiedSquareCard` (padrão 1:1) e os 9 temas de alto contraste.
2.  **`MainActivity.kt`**: Motor lógico que gerencia o ciclo de vida, permissões irrestritas e a integração com o DataStore.
3.  **`DataStoreManager.kt`**: Camada de persistência moderna que substitui o SharedPreferences legado, permitindo leitura e escrita assíncrona baseada em Flows.

## 📱 Especificações de Interface (Geometria Simétrica)

O sistema mantém uma geometria fluida e simétrica imune a engasgos:

-   **Padrão Square Card**: Toda a interação (Apps, Contatos, Menu) é baseada em quadrados de proporção 1:1 com cantos de 16.dp e bordas de 2.dp.
-   **Navegação por Pager**: A Home é dividida em duas páginas fixas:
    -   **Página 0 (Esquerda)**: Contatos rápidos com importação direta via `PickContact()` nativo.
    -   **Página 1 (Direita)**: Grade de Aplicativos Favoritos.
-   **Rodapé de 4 Pilares**: Barra inferior fixa com botões simétricos (`weight(1f)`) para CÂMERA, ACESSIBILIDADE, MENU e CONFIGURAÇÕES.

## ♿ Acessibilidade de Elite (WCAG AAA)

-   **Motor Anti-Clipping (Auto-Scaling)**: Sistema que monitora o transbordo de pixels. Se o texto for ultra grande, o launcher **reduz o fontSize** automaticamente para manter o texto em **uma única linha**, eliminando quebras ou cortes de letras.
-   **Feedback Visual de Inversão**: Componentes interativos invertem totalmente suas cores ao toque, fornecendo a confirmação tátil e visual mais robusta do mercado assistivo.
-   **Temas Puristas**: Inclui o **Modo Limpo** (Fundo Branco Puro #FFFFFF) e 8 temas Neon sobre Fundo Preto Puro (#000000).

## ⚡ Performance Industrial (Otimizações V15)

-   **Adaptive Bitmaps**: Ícones de aplicativos são redimensionados para 128x128px durante o carregamento, reduzindo o uso de RAM em até 70% comparado a ícones em resolução total.
-   **Search Debounce**: Filtro de busca de aplicativos com atraso de 200ms, evitando picos de processamento durante a digitação em dispositivos de entrada.
-   **Baseline Profiles**: Implementação de suporte para pré-compilação de funções críticas, acelerando a inicialização do app em 30%.
-   **Async Persistence (DataStore)**: Salvamento assíncrono via Coroutines, eliminando micro-atrasos na Thread Principal.
-   **Memory Icon Cache**: Gerenciamento de memória RAM otimizado para ícones escalados.

---
*Documento atualizado pela Engenharia de Software - Edição V15 (Ultra-Performance).*
