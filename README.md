# Rádio do Pai · Pioneer N-30

Versão 0.3 para Android 8 ou posterior. Liga o telefone ao Wi-Fi doméstico com IPv4 privado, na mesma rede do Pioneer. A app não precisa de Termux, computador, YTuner ou Raspberry Pi.

A interface segue o tema claro ou escuro do telemóvel. A partir do Android 12, acompanha também as cores Material You escolhidas nas definições do sistema. Nos equipamentos com Android 13 ou posterior, o ícone pode acompanhar as cores do tema quando os ícones temáticos estão ativos.

## Sesimbra FM

Escolhe **Portugal › Sesimbra FM › Ouvir no Pioneer**. No comando, procura **29 Sesimbra FM MP3** no Music Server. A emissão testada tem 128 kbps, 44,1 kHz e dois canais. Não foi identificada uma fonte FLAC.

## Escolher uma rádio

A app abre na Mellow Mix FLAC e memoriza a última estação escolhida. Toca em **Favoritas** ou **Portugal**, escolhe uma rádio e toca em **Ouvir no Pioneer**. O botão de formato permite escolher outra fonte quando existe uma alternativa configurada; a opção preferida é selecionada por defeito. Há 24 rádios com escolha de formato (32 fontes alternativas). Os quatro canais da Radio Paradise, The Cheese e as três rádios Naim têm FLAC, AAC e MP3. A JB Radio 2 tem FLAC e AAC, mas ambos os endereços devolveram HTTP 503 na última verificação fornecida. Não há mudança automática para um formato com perdas. Depois de começares a ouvir, a mudança de estação ou formato aplica-se automaticamente à reprodução no telemóvel ou ao controlo direto do Pioneer. Se ouvires nos dois, ambos acompanham a seleção. Com a reprodução parada, escolhe a estação e toca em Ouvir para começar. A lista MUSIC SERVER continua a apresentar uma entrada por estação, com o formato preferido.

Para ouvir no próprio telefone, escolhe **Ouvir no telemóvel**. A reprodução pode continuar com o ecrã bloqueado e pode ser pausada pelos controlos de multimédia do Android ou parada com **Parar no telemóvel**. Utiliza a mesma fonte da estação escolhida e não precisa de ligação ao Pioneer. A partilha para o Pioneer tem um controlo de paragem separado.

**Favoritas** contém os quatro canais da Radio Paradise, JB Radio 2, The Cheese, BBC Radio 6 Music, Smooth FM, Naim Jazz, Naim Radio, Naim Classical e Rádio Bossa Nova Hits. O endereço da antiga Eclectic Mix identifica a emissão como Global Mix. Para Bossa Nova Hits usei Bossa Nova Brazil, uma correspondência provável que o ouvinte deve confirmar. A Chill Out Zone original e a McIntosh Music aparecem no fim da lista como encerradas. Não são enviadas ao leitor.

**Portugal** contém Antena 1, Antena 2, Antena 3, RTP Fado, RTP África, Rádio Comercial, RFM, M80, M80 Nacional, Rádio Renascença, TSF, Rádio Observador, Smooth FM, Smooth Jazz, Rádio RIO Odemira, Cidade FM, Mega Hits e Sesimbra FM (103,9 MHz). A Smooth FM aparece nas duas secções, mas ocupa apenas uma posição no leitor.

**No Pioneer** há uma lista única com as 29 rádios e uma faixa de teste no fim. A lista não grava nem apaga favoritos na memória do Pioneer.

## Primeiro ensaio

1. Repõe DHCP On no Pioneer se ele ainda apontar para o portátil como DNS. Desliga os servidores antigos para não confundir as listas. Não é preciso alterar o router.
2. Liga o telemóvel ao Wi-Fi de casa, na rede do leitor. Evita VPN e redes de convidados. Começa com volume baixo. Não é necessário emparelhar por Bluetooth.
3. Abre a app e toca em **Ouvir no Pioneer**. A primeira seleção é Mellow Mix FLAC. Permite as notificações se quiseres parar pela notificação. A app só inicia a partilha quando a pedes.
4. Se a reprodução não começar, deixa a app ativa. Carrega em **MUSIC SERVER** no comando do N-30 e escolhe **Radio do Pai Android › 01 Mellow Mix FLAC**. Também podes usar **Ativar lista no Music Server** desde o início.
5. Se o servidor aparecer mas a emissão falhar, escolhe **30 Teste local 9 s**, depois **08 Smooth FM 103.0 AAC** e **01 Mellow Mix FLAC**. Se não aparecer, volta a abrir Music Server após 30 segundos. Confirma o Wi-Fi, o cabo e a ausência de isolamento entre dispositivos.
6. Bloqueia o ecrã, deixa tocar 15 minutos e verifica se continua a tocar. Em caso de interrupções, verifica se o Android restringe o funcionamento desta app em segundo plano. O telemóvel tem de ficar na rede durante a sessão.
7. Toca em **Parar** na notificação ou **Parar e desligar a partilha** na app. Isto fecha as ligações da app. O som já recebido pelo N-30 pode ainda tocar alguns segundos. A partilha também termina se o telefone sair do Wi-Fi ou após 15 minutos sem transmissão.

## Funcionamento e limites

A app memoriza a última seleção feita no telemóvel. Toca em **Ouvir no Pioneer** para iniciar o controlo direto. Durante essa sessão, as alterações de estação e formato são enviadas automaticamente ao leitor. O catálogo do comando mantém a ordem fixa, com a Mellow Mix FLAC em primeiro lugar. O modo direto procura um único leitor Pioneer N-30 via SSDP com AVTransport. Se o modelo não for reconhecido ou o leitor não aceitar o pedido, usa o comando. A app não liga o amplificador, não muda o volume e não confirma o som das colunas. «A enviar» significa que um cliente está a receber dados.

O servidor UPnP expõe apenas um catálogo fixo e o áudio na sub-rede Wi-Fi, sem autenticação. Usa-o apenas em casa. As fontes são HTTPS, exceto a Sesimbra FM e as três emissões da Naim Classical, que podem transmitir por HTTP no próprio servidor. A Rádio Observador usa agora uma fonte HTTPS. O controlo local e a transferência para o leitor usam HTTP, como no servidor anterior. A app não lê ficheiros pessoais, não pede credenciais e não contém publicidade ou telemetria.

O serviço em primeiro plano usa a rede e mantém o processador disponível durante a sessão. O sistema pode interrompê-lo. A app não usa o DNS do YTuner, o menu INTERNET RADIO ou os antigos Favorites. As estações foram configuradas a partir de fotografias do visor. O áudio conserva o formato da fonte. Para a BBC e as estações da RTP, o programa retira os segmentos AAC das listas HLS sem voltar a comprimir o áudio. No caso de Ogg-FLAC, a app retira o contentor Ogg sem voltar a comprimir o áudio.

## Compilação

Abre a pasta que contém settings.gradle.kts no Android Studio com JDK 17 e SDK 35. Usa Gradle 8.11.1, Android Gradle Plugin 8.9.2 e Kotlin 2.1.21. O projeto não requer chaves de API. Em Windows executa gradlew.bat :app:assembleDebug. A versão 0.3 pode ser instalada sobre as versões 0.1 e 0.2 se tiveres usado os APK distribuídos nesta conversa. O resultado de uma compilação local fica em app/build/outputs/apk/debug/app-debug.apk. O APK de ensaio fornecido em separado foi montado com o compilador Kotlin e as ferramentas Android de linha de comandos. A chave de teste não faz parte deste arquivo. Para instalar uma compilação com outra assinatura é preciso remover a anterior.

## Validação do núcleo em computador

O ecrã usa Jetpack Compose e Material 3. Para executar os testes da interface num emulador Android, usa `./gradlew :app:connectedDebugAndroidTest` com o emulador ligado. Os testes do ecrã utilizam ações de reprodução simuladas para verificar a seleção de estação e formato, a partilha pelo Music Server, o teste local e os controlos de paragem. Os testes do ViewModel verificam a recriação da Activity, a atualização do estado da partilha, os eventos do Media3 durante a reprodução da amostra local e a mudança automática da emissão selecionada.

Para verificar o estilo Kotlin do módulo Android, executa `./gradlew :app:ktlintCheck` (no Windows, `gradlew.bat :app:ktlintCheck`). A configuração está em `.editorconfig`. O programa autónomo em `tests/Check.kt` não pertence ao módulo Android e não é verificado por esta tarefa. Para formatar o módulo, existe `./gradlew :app:ktlintFormat`; revê as alterações antes de as guardar.

O ficheiro tests/Check.kt é um programa JVM independente. Com JDK, Kotlin e FFmpeg instalados, em Linux ou macOS, executa a partir desta pasta

```sh
k=app/src/main/java/pt/radiodopai
f=app/src/main/res/raw/teste.flac
ffmpeg -v error -y -i "$f" -c:a copy -f ogg teste.ogg
kotlinc "$k/Audio.kt" "$k/Upnp.kt" "$k/Player.kt" "$k/Streams.kt" tests/Check.kt -include-runtime -d teste.jar
java -jar teste.jar "$f" teste.ogg saida.flac direto.flac
ffmpeg -v error -y -i "$f" -f s16le original.pcm
ffmpeg -v error -y -i saida.flac -f s16le saida.pcm
cmp original.pcm saida.pcm
```

O teste usa a interface de loopback, um servidor HTTP e um recetor AVTransport simulados. A descoberta real por Wi-Fi, a interface Android e o N-30 físico exigem um ensaio no local.

## Validação das emissões

Em dezembro de 2026 foi possível descodificar amostras das 29 fontes após passagem pelas rotinas Kotlin. Para as nove emissões FLAC comparou-se ainda o áudio PCM da fonte e o da saída, com resultados idênticos nas amostras. Estes testes não asseguram a disponibilidade futura, a compatibilidade de cada formato no N-30 ou a estabilidade em segundo plano no Pixel.

As fontes preferidas estão na lista `stations` em `Audio.kt`, e as restantes em `alternativeStreams`. Os endereços adicionais provêm do ficheiro `RadioDoPai-streams.json` fornecido pelo Francisco, com verificação datada de 20 de dezembro de 2026. A descodificação das amostras indicada no ficheiro ainda não foi repetida nesta app ou testada nos dois equipamentos. O código de leitura de segmentos da BBC e da RTP está em Streams.kt. Não é um leitor HLS genérico. Se a rádio trocar o endereço ou o formato, atualiza a fonte e testa novamente.

## Referências para a identificação dos favoritos

- [Chill Out Zone](https://www.hiresaudio.online/chill-out-zone-plus/)
- [McIntosh Music](https://players.customchannels.net/mcintosh/index.html)
- [Rádio Bossa Nova Hits](https://www.radios.com.br/aovivo/radio-bossa-nova-hits/31002)
- [Radio Paradise](https://radioparadise.com/)
