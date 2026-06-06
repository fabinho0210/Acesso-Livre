# Documentação Técnica - Launcher Neo-Access (Maturidade V16 - Refined Edition)

Este documento detalha a arquitetura sênior, as funcionalidades responsivas e as otimizações de hardware de última milha implementadas no projeto **Acesso Livre / Neo-Access**.

## 🛠 Arquitetura de Software (Engine V16 - Clean & Fast)

O projeto utiliza uma arquitetura baseada em **Unidade Geométrica Fundamental**, persistência reativa via **Jetpack DataStore** e um motor de processamento de imagem ultra-otimizado. A versão V16 foca na remoção de redundâncias e eficiência de memória.

1.  **`ComponentesDesign.kt`**: Motor visual contendo o sistema de **Auto-Scaling**, o componente `UnifiedSquareCard` (padrão 1:1) e os 9 temas de alto contraste.
2.  **`MainActivity.kt`**: Motor lógico que gerencia o ciclo de vida e permissões, agora operando sem ViewModels redundantes para máxima velocidade de resposta em dispositivos de entrada.
3.  **`DataStoreManager.kt`**: Camada de persistência moderna e assíncrona baseada em Flows, eliminando completamente o legado do SharedPreferences.

## 📱 Especificações de Interface (Geometria Simétrica)

O sistema mantém uma geometria fluida e simétrica imune a engasgos:

-   **Padrão Square Card**: Toda a interação (Apps, Contatos, Menu) é baseada em quadrados de proporção 1:1 com cantos de 16.dp e bordas de 2.dp.
-   **Navegação por Pager**: A Home é dividida em duas páginas fixas:
    -   **Página 0 (Esquerda)**: Contatos rápidos com importação direta via `PickContact()` nativo.
    -   **Página 1 (Direita)**: Grade de Aplicativos Favoritos.
-   **Rodapé de 4 Pilares**: Barra inferior fixa com botões simétricos para CÂMERA, ACESSIBILIDADE, MENU e CONFIGURAÇÕES.

## ♿ Acessibilidade de Elite (WCAG AAA)

-   **Motor Anti-Clipping (Auto-Scaling)**: Monitora o transbordo de pixels, reduzindo dinamicamente o `fontSize` para manter o texto em **uma única linha**.
-   **Feedback Visual de Inversão**: Componentes interativos invertem cores ao toque para confirmação visual robusta.
-   **Temas Puristas**: Fundo Branco Puro (#FFFFFF) ou 8 temas Neon sobre Fundo Preto Puro (#000000).

## ⚡ Performance Industrial (Otimizações V16)

-   **Memory LruCache**: Gerenciamento de ícones via `LruCache` (8ª parte da RAM disponível), evitando Memory Leaks e garantindo reciclagem imediata.
-   **Adaptive Bitmaps**: Redimensionamento nativo para 128x128px, reduzindo o uso de RAM em até 70%.
-   **Code Pruning**: Remoção de funções "fantasmas" e imports obsoletos, diminuindo o tamanho do dex e o tempo de inicialização.
-   **Search Debounce**: Filtro de busca com atraso de 200ms para estabilidade de CPU.
-   **Async Persistence**: Salvamento 100% assíncrono via Coroutines (Dispatchers.IO).

---
*Documento atualizado pela Engenharia de Software - Edição V16 (Refined Performance).*
