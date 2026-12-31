# Galaxy Service Panel

[日本語](../README.md) · [English](../README.en.md) · [한국어](README.ko.md) · [简体中文](README.zh-CN.md) · [繁體中文](README.zh-TW.md) · [Русский](README.ru.md) · [**Português (Brasil)**](README.pt-BR.md) · [Bahasa Indonesia](README.id.md) · [Türkçe](README.tr.md) · [Español](README.es.md)

O Galaxy Service Panel é um módulo Vector que torna o Samsung Service Mode mais fácil de ler. Para abrir o Service Mode, digite `*#0011#` no teclado do aplicativo Telefone da Samsung.

## Requisitos

- Dispositivo Galaxy com Android 15–17 (`arm64-v8a`, `minSdk = 35`, `targetSdk = 37`)
- Vector com suporte à libxposed API 102

Testado em um Galaxy S26 Ultra com Android 17. O módulo aplica a formatação somente quando o layout do Service Mode e as classes e métodos necessários correspondem; telas não suportadas mantêm o visual original.

## Instalação e uso

1. Instale o APK de lançamento assinado pelo [OneUI Mods Manager](https://github.com/OneUI-Mods/OneUIModsManager) ou [Releases](https://github.com/OneUI-Mods/galaxy-service-panel/releases).
2. No Vector, ative o Galaxy Service Panel e selecione **Service mode RIL** como escopo.
3. Carregue o módulo no processo de telefonia após a instalação e cada atualização. Quando o Service Mode estiver fechado, o hot reload do Vector também é suportado.
4. Digite `*#0011#` no teclado do Telefone da Samsung.

O Service Mode compartilha o processo com as funções de telefonia. Caso precise recarregar o processo, faça isso quando uma breve interrupção em chamadas ou conectividade não for problema.

## Exibição do Service Mode

- Os valores de diagnóstico são organizados em SIM e conexão, LTE (4G) e NR (5G), com quebra de linha automática conforme a largura da tela e o tamanho do texto.
- A aba **Texto original** exibe os números de linha e o texto original; mantenha uma linha pressionada e toque em **Copiar** para copiá-la.
- As ações do menu original e as atualizações ao vivo continuam funcionando normalmente.

### Compatibilidade de texto

O módulo preserva espaços não separáveis e caracteres semelhantes para evitar que linhas desapareçam ou fiquem truncadas.

## Aparência e configurações

As configurações do Galaxy Service Panel suportam temas claro e escuro do Material 3 e todos os 10 idiomas suportados. Você pode alterar o idioma a qualquer momento pelo menu **Idioma** na barra superior.

- **Exibição** — ativa ou desativa a formatação, ajusta o tamanho do texto (12–20 sp) e alterna as cores dinâmicas (Material You) em dispositivos compatíveis; quando desativado ou indisponível, usa o tema azul padrão.
- **Pré-visualização** — permite conferir o layout com dados de exemplo.
- **Sobre** — exibe o status do módulo e dá acesso a **Licenças de código aberto**, com busca e cópia do texto completo em tela cheia.

## Idiomas suportados

O aplicativo oferece suporte a todos os 10 idiomas abaixo:

- 日本語 / English / 한국어 / 简体中文 / 繁體中文 / Русский / Português (Brasil) / Bahasa Indonesia / Türkçe / Español

Você pode alternar o idioma pelo **seletor de idioma interno** no menu da barra superior (todos os 10 idiomas + Idioma do sistema) ou em **Configurações → Aplicativos → Idiomas dos apps** no Android 13+ (`android:localeConfig`).

## Primeiro desbloqueio após a inicialização

A inicialização que depende de configurações ou do cache de descoberta aguarda o primeiro desbloqueio após a inicialização do aparelho. O módulo usa o evento de desbloqueio do Android sem polling ou serviço residente; bloquear a tela novamente não repete a inicialização e preserva a economia de energia e a segurança com a tela apagada.

## Proteção contra falhas

Erros de formatação restauram o layout original. A proteção compartilhada (`PhoneGuard`, baseada no `xposed-runtime-kit`) desativa a formatação automaticamente após **três falhas em dois minutos** enquanto a tela formatada estiver visível, ignorando ANRs em segundo plano sem relação, recarregamentos manuais e encerramentos por causa desconhecida.

A proteção é redefinida automaticamente quando a versão do módulo, a versão do app alvo ou o fingerprint do sistema (`Build.FINGERPRINT`) mudam. Também é possível reativar manualmente em **Limpar proteção e ativar** na aba **Sobre**.

Para manter a thread principal responsiva, o `PhoneGuard` executa gravações em disco e verificações de estado em uma thread dedicada em segundo plano. O módulo também usa o `InlineDeoptimizer` compartilhado para evitar perda de hooks por inlining do ART.

## Compatibilidade após atualizações

Após atualizar o aplicativo alvo, abra o Galaxy Service Panel uma vez, aguarde o término da preparação e reabra o Service Mode. Nenhum outro aplicativo do OneUI Mods é necessário.

Os resultados do DexKit são armazenados em cache privado por geração (módulo, app alvo, sistema operacional e demais parâmetros) e reutilizados sem nova varredura enquanto a geração não mudar. Recursos sem correspondência única são ignorados; a compatibilidade com todas as atualizações de sistema ou app não é garantida.

## Limitações

O módulo altera apenas a exibição: configurações de modem, frequências, SIM e intervalos de atualização permanecem intactos. Nenhum dado de diagnóstico é salvo ou transmitido, e o processo de telefonia ou o dispositivo nunca são reiniciados automaticamente.

## Otimizações do APK de lançamento

A compilação de lançamento usa R8 para reduzir código DEX e recursos e inclui apenas bibliotecas nativas `arm64-v8a` e os 10 idiomas suportados, reduzindo o tamanho do APK e a memória ocupada pelo DEX residente no processo de telefonia.

## Desenvolvimento e licenças

Consulte o [guia do desenvolvedor (japonês)](development.md) e o [ambiente de compilação](build-environment.md) para instruções de compilação, arquitetura e verificação. Relate problemas em [Issues](https://github.com/OneUI-Mods/galaxy-service-panel/issues) com modelo do dispositivo, versões do sistema e do app alvo e passos para reproduzir.

Veja [LICENSE](../LICENSE) para a licença do módulo e os avisos de terceiros no app ou incluídos no pacote para as dependências. Não é um aplicativo oficial da Samsung.

[Catálogo de apps OneUI Mods](https://github.com/OneUI-Mods)

## Apoie o desenvolvimento

Se este projeto é útil para você, considere apoiar meu trabalho pelo [GitHub Sponsors](https://github.com/sponsors/ryuya0124).

[![Apoie o desenvolvimento](https://img.shields.io/badge/Sponsor-EA4AAA?style=for-the-badge&logo=githubsponsors&logoColor=white)](https://github.com/sponsors/ryuya0124)
