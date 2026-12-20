# Rádio do Pai · contexto para continuar o desenvolvimento

Documento de passagem de contexto da versão 0.3, de 20 de dezembro de 2026. A versão efetiva do projeto aberto pode ser anterior ou já conter alterações do Francisco.

## O que interessa ao utilizador

O Francisco desenvolve para Android em Kotlin. A app é para o pai, que usa um Google Pixel 7a pessoal. A versão exata do Android ainda não foi confirmada. O leitor é um Pioneer N-30 original, ligado por Ethernet ao router da NOWO. O Pixel usa o Wi-Fi da mesma rede doméstica.

O objetivo é ligar a aparelhagem, abrir a app e tocar em **Ouvir no Pioneer**. A primeira escolha é **Radio Paradise Mellow Mix FLAC**. Depois a app recorda a última estação escolhida no telemóvel. O pai deve poder bloquear o ecrã, continuar a usar o telefone e parar a sessão sem procurar o comando. Se o controlo direto falhar, deve poder escolher a rádio no comando original.

A solução Android procura dispensar um Raspberry Pi, portátil, Termux, root e alterações ao router. O telefone tem de permanecer ligado à rede durante a transmissão. O Pioneer recebe áudio por rede e não por Bluetooth. O DAC e o volume continuam do lado da aparelhagem.

## O que já foi comprovado

| Ensaio | Resultado | Limite da conclusão |
|---|---|---|
| Servidor UPnP em Python no Windows, com o Pioneer real | MUSIC SERVER reproduziu Mellow Mix FLAC. A fonte indicou 16 bits e 44,1 kHz. | É a referência para a solução Android. |
| YTuner 1.2.6 em WSL 1 com o Pioneer real | INTERNET RADIO tocou MP3 e AAC. O FLAC direto falhou e o leitor avançou para AAC. | HTTP 200 não prova que o leitor descodificou áudio. |
| YTuner e FFmpeg no portátil | A Mellow Mix FLAC descodificada para LPCM de 16 bits e 44,1 kHz tocou pelo menu INTERNET RADIO. O utilizador confirmou os favoritos e o teste de utilização diária. | O favorito dependia daquele servidor e do seu endereço. |
| Kotlin em computador | Catálogo, teste local, HTTP, SOAP e pedidos AVTransport para leitor simulado. Amostras das emissões passaram pelas rotinas de áudio. | Não prova descoberta multicast nem reprodução no equipamento real. |
| APK Android | Compilado e assinado com ferramentas de linha de comandos. | Ainda não houve confirmação de instalação ou reprodução do APK no Pixel 7a com o N-30. |
| Interface Compose (emulador Pixel 7, Android 14) | A versão anterior e a versão Compose foram instaladas e comparadas visualmente. O teste instrumentado passou para seleção explícita de estação e formato, ações de reprodução e paragem, Music Server e teste local. | O teste usa ações simuladas. A utilização no Pixel 7a físico e a reprodução no N-30 continuam por validar. |
| Material You (emulador Pixel 7, Android 14) | Comparação visual dos modos claro e escuro com cores dinâmicas. Os três testes de interface passaram em ambos os modos, incluindo as cores do sistema e as paletas de reserva. | A reprodução continua simulada nos testes de interface. O ícone temático e a utilização no Pixel 7a físico ainda não foram validados. |
| Edge-to-edge (emuladores Android 14 e 16) | Os quatro testes de interface passaram no Pixel 7 com gestos e com três botões, e no Android 16. O teste de margens passou também em modo horizontal no Android 16. O Espresso foi atualizado para 3.7.0 para permitir os testes nesta versão. | Os testes usam ações de reprodução simuladas. A utilização no Pixel 7a e no Pioneer físicos continua por validar. |
| ViewModel, StateFlow e coroutines (computador) | Compilação do APK, ktlint e lint concluídos. O ensaio JVM confirmou o catálogo, a partilha HTTP, o AVTransport simulado e o cancelamento antes de Play. O PCM da amostra original e da saída coincide. | O teste usa uma amostra local e um recetor simulado. |
| ViewModel, StateFlow e coroutines (emulador Pixel 7, Android 14) | Os sete testes instrumentados passaram, incluindo a recriação da Activity, a atualização do estado da partilha e a reprodução e paragem da amostra FLAC no Media3. O teste detetou um problema de empacotamento do FLAC local que foi corrigido. | A partilha e o Pioneer usam estados ou ações simulados. A reprodução foi verificada pelo estado do Media3 no emulador. |
| Mudança automática de estação e formato (emulador Pixel 7, Android 14) | Os nove testes instrumentados passaram. A mudança no telemóvel foi verificada a partir da reprodução da amostra local e dos itens selecionados no Media3. Os comandos de seleção para o Pioneer e a independência do modo Music Server foram verificados com uma aplicação de teste que regista os pedidos ao serviço. Compilação, lint e ktlint concluídos. | A reprodução das emissões selecionadas no Pixel 7a físico e a mudança no N-30 físico continuam por validar. |
| Logótipos e música em direto (computador e emulador Pixel 7, Android 14) | Os 11 testes instrumentados passaram, incluindo a associação dos 29 logótipos às fontes preferidas e alternativas, a interpretação de respostas de metadados, a pesquisa de capas por correspondência exata e a apresentação e remoção de uma capa de teste. A compilação, ktlint e lint passaram. O teste JVM confirmou que os bytes MP3 com blocos ICY, depois de removidos, coincidem com os bytes originais. O PCM da amostra FLAC continuou idêntico. Foram consultadas respostas reais da Radio Paradise, BBC Radio 6 Music, Rádio Comercial, M80, Smooth FM, Cidade FM e Deezer em computador. | Os testes de interface usam metadados e uma capa de amostra. A receção dos metadados durante a reprodução das emissões reais no Pixel 7a e no Pioneer físicos continua por validar. |
| Otimização dos logótipos (emulador Pixel 7, Android 14) | Os 11 testes instrumentados passaram com nove recursos vetoriais e 17 recursos WebP. A compilação, ktlint e lint passaram. O peso dos logótipos no APK passou de 774 849 para 163 470 bytes. | Foram verificados os recursos e a apresentação no emulador. |

A app atual usa UPnP e MUSIC SERVER. O YTuner era uma experiência distinta com DNS e HTTP nas portas 53 e 80. Não se adotou essa configuração para um telemóvel pessoal que sai de casa. Se o N-30 ainda apontar para o portátil, repor o DHCP em On, como estava originalmente. Os IP da sessão de teste eram temporários. Não os gravar no código.

## Preferências e estações

- Cada estação mantém uma entrada na lista MUSIC SERVER. A app permite escolher explicitamente outro formato quando existe uma fonte alternativa identificada; a opção preferida é a predefinida. Não recomprimir FLAC nem mudar automaticamente para um formato com perdas. O ficheiro `RadioDoPai-streams.json` fornecido pelo Francisco (20 de dezembro de 2026) identifica 32 fontes alternativas para 24 das 29 rádios. O ficheiro regista amostras descodificadas, exceto as duas opções da JB Radio 2, que devolveram HTTP 503 (o FLAC tinha funcionado anteriormente). Nenhuma destas novas fontes foi validada no Pixel ou Pioneer com a app. Os formatos e identificadores preferidos foram preservados, incluindo MP3 na Rádio Observador, agora com a fonte HTTPS fornecida (não há bitrate comparativo para escolher entre MP3 e AAC).
- Os favoritos da app foram reconstruídos a partir de quatro fotografias do visor. A app não sincroniza nem apaga os Favorites do menu INTERNET RADIO.
- Nove favoritos em FLAC. Radio Paradise Mellow, Main, Global e Rock, JB Radio 2, The Cheese 88.4 FM, Naim Jazz, Naim Radio e Naim Classical. Não presumir que todos têm a mesma resolução. Nas amostras, a JB Radio 2 indicou 24 bits e a The Cheese 48 kHz.
- Outros favoritos ativos. BBC Radio 6 Music, Smooth FM 103.0 e Rádio Bossa Nova Hits. O endereço da Eclectic Mix identifica-se hoje como Global Mix. Bossa Nova Brazil é uma correspondência provável para Rádio Bossa Nova Hits, por confirmar com o pai.
- Chill Out Zone e McIntosh Music encerraram. A app apresenta-as como indisponíveis. Não trocar por homónimos sem identificar a diferença.
- Na versão 0.3 há 12 favoritas ativas e 18 portuguesas. A Smooth FM pertence às duas secções. O leitor recebe 29 rádios distintas mais um teste local de 9 segundos. A lista completa está em Audio.kt.
- A versão 0.2 ainda não tinha Sesimbra FM. Na 0.3 foi adicionada no final de Portugal, antes do teste local. O identificador é sesimbra.mp3 e a fonte é http://centova.radios.pt:9444/stream/1/ . O servidor identificou a estação como Sesimbra FM. A amostra era MP3 estéreo a 128 kbps e 44,1 kHz. Não se confirmou uma emissão em FLAC.

## Onde mexer

O módulo app usa Kotlin, pacote pt.radiodopai, Jetpack Compose e Material 3. O código está em app/src/main/java/pt/radiodopai. O tema Material You segue as cores do sistema a partir do Android 12 e o modo claro ou escuro definido no telefone. Em versões anteriores, usa paletas inspiradas nas cores da interface original. O ícone adaptável disponibiliza a variante monocromática para os ícones temáticos do Android 13 ou posterior. A interface edge-to-edge permite deslocar o conteúdo por trás das barras de sistema. As margens acompanham os recortes do ecrã e a proteção translúcida acompanha o tema, preservando a legibilidade das barras. O ecrã apresenta a estação e o formato selecionados, o estado da partilha e os controlos independentes de reprodução no Pioneer e no telemóvel. O primeiro toque em Ouvir inicia a reprodução. As mudanças de estação e formato passam automaticamente para os destinos onde a reprodução está ativa ou a preparar. Se os dois destinos estiverem ativos, ambos acompanham a seleção. A partilha ativada apenas para seleção pelo comando continua a funcionar de forma independente.

| Ficheiro | Responsabilidade |
|---|---|
| MainActivity.kt | Permissões, ligação ao ViewModel e recolha de estado Compose de acordo com o ciclo de vida da Activity. |
| RadioViewModel.kt | Seleção e preferências, SavedStateHandle para recriação, pedidos de reprodução e StateFlow com o estado do ecrã. A chave lastPath evita que uma reordenação mude a estação guardada. |
| PhonePlaybackController.kt | Ligação assíncrona ao Media3, observação de eventos do leitor e cancelamento de pedidos anteriores. |
| PhonePlaybackService.kt | Sessão Media3 e reprodução no telemóvel em segundo plano. |
| RadioSharing.kt | StateFlow com o estado da sessão Pioneer (estado, mensagem e endereço Wi-Fi). |
| RadioScreen.kt | Ecrã e diálogos de seleção em Compose e Material 3, com pré-visualizações no Android Studio. |
| RadioTheme.kt | Cores dinâmicas Material You e paletas de reserva nos modos claro e escuro. |
| RadioService.kt | Serviço em primeiro plano connectedDevice, coroutines ligadas à sessão, comandos UPnP em Dispatchers.IO, notificação, gestão de Wi-Fi e bloqueios, fim após 15 minutos sem transmissão. |
| Audio.kt | Catálogo, grupos, alinhamento de tramas e remoção do contentor Ogg para entregar FLAC nativo sem recodificação. |
| Streams.kt | Acesso às fontes, remoção dos blocos ICY e extração de AAC dos segmentos HLS da RTP e BBC. |
| StationLogos.kt | Associação dos logótipos incluídos no APK aos identificadores persistentes das estações. |
| NowPlaying.kt | Metadados dos serviços públicos, procura de capa por correspondência de artista e título, e cache de imagens. |
| Upnp.kt | SSDP, servidor HTTP local, ContentDirectory e catálogo DIDL-Lite. |
| Player.kt | Descoberta do N-30 e controlo AVTransport por SetAVTransportURI e Play. |
| tests/Check.kt | Teste autónomo de JVM. Não é uma tarefa de testes Android do Gradle. |

O ViewModel conserva a seleção durante a recriação da Activity e agrega o estado dos dois serviços. Os eventos do Media3 e do servidor atualizam a interface através de StateFlow. A mudança automática usa o estado de reprodução do Media3 e o estado de controlo direto da sessão Pioneer. Os pedidos de seleção destinados ao Pioneer só são aceites numa sessão de controlo direto existente, para evitar reativar a partilha após a paragem. A sessão UPnP tem um âmbito de coroutines próprio e os pedidos de controlo mais recentes cancelam os anteriores. As operações de sockets e HTTP continuam síncronas no núcleo JVM e executam fora da thread da interface. O recurso `teste.flac` é guardado sem compressão ZIP no APK para permitir a sua abertura pelo Media3 através de um descritor de ficheiro.

O servidor só deve funcionar na rede doméstica enquanto a sessão estiver ativa. Aceita pedidos locais sem autenticação para rotas definidas. O controlo local usa HTTP. A Sesimbra FM usa HTTP. A Naim Classical pode redirecionar os três formatos para HTTP no mesmo servidor, porta 8250. A app admite apenas os três destinos correspondentes no servidor UPnP e usa esses endereços HTTP conhecidos na reprodução local. O alinhamento de MP3 suporta MPEG-1, MPEG-2 e MPEG-2.5 Layer III, necessário para as fontes de 22,05 kHz identificadas no catálogo. Evitar transformar o servidor num proxy de URLs arbitrários.

## Próxima validação útil

A app inclui também reprodução no próprio telemóvel com Media3 e a fonte de cada estação, sem alternativa automática com perdas. A reprodução local e a partilha UPnP têm controlos de paragem separados. A reprodução local, as fontes HLS/FLAC e o funcionamento com o ecrã bloqueado ainda precisam de validação no Pixel físico.

1. Verificar a versão aberta e preservar eventuais alterações locais. Executar no Windows `gradlew.bat :app:assembleDebug` e, se possível, `gradlew.bat :app:lintDebug`. As instruções do teste JVM estão no README. A compilação local do Android Studio pode usar outra assinatura. Evitar perder a instalação atual sem necessidade.
2. No Pixel, ligar ao Wi-Fi de casa, permitir notificações se desejado e testar com volume baixo. Começar pelo teste local de 9 segundos. Confirmar que o N-30 aparece, que a app envia áudio e que este se ouve nas colunas.
3. Testar Mellow Mix, Sesimbra FM, Antena 2 e BBC Radio 6 Music para cobrir FLAC, MP3 e duas variantes HLS. Confirmar também MUSIC SERVER › Radio do Pai Android com o comando.
4. Deixar o ecrã bloqueado mais de 15 minutos com áudio ativo. Verificar troca de estação, Parar na notificação, perda de Wi-Fi e encerramento sem transmissão.
5. Se o comando funcionar e o arranque direto falhar, verificar a descrição UPnP real do N-30, a identificação do modelo e as respostas SOAP. Se a lista não aparecer, investigar multicast e permissões da rede local na versão efetiva do Android. Se apenas uma estação falhar, verificar o URL, os redirecionamentos e o formato recebido.

A mensagem «A enviar» significa que o servidor enviou dados. Não é confirmação de som nas colunas. Os logótipos das 29 estações estão incluídos no APK e associados aos identificadores preferidos, também usados pelas fontes alternativas. Nove recursos são VectorDrawable obtidos de SVG das estações e 17 são imagens WebP otimizadas, preservando as ilustrações e as versões de logótipo que não dispunham de um SVG adequado. As quatro emissões da Radio Paradise partilham o símbolo vetorial da marca. A otimização reduziu os recursos de logótipo empacotados de 774 849 para 163 470 bytes e o APK de 14 414 263 para 13 802 683 bytes. A app apresenta a informação musical dos dois destinos. O Media3 fornece metadados durante a reprodução local; na partilha UPnP, o servidor separa os blocos ICY do áudio antes do alinhamento ou da remoção do contentor. Os serviços públicos da Radio Paradise, BBC Radio 6 Music e quatro estações do grupo Bauer complementam os metadados. As capas são obtidas do fornecedor da emissão, dos metadados incorporados ou de uma correspondência exata de artista e título na pesquisa pública da Deezer. Na ausência de informação, a app apresenta o logótipo. A consulta de metadados e capas não condiciona a reprodução.
