# Rádio do Pai · Pioneer N-30

Versão 0.3 para Android 8 ou posterior. Liga o telefone ao Wi-Fi doméstico com IPv4 privado, na mesma rede do Pioneer. A app não precisa de Termux, computador, YTuner ou Raspberry Pi.

A interface segue o tema claro ou escuro do telemóvel. A partir do Android 12, acompanha também as cores Material You escolhidas nas definições do sistema. Nos equipamentos com Android 13 ou posterior, o ícone pode acompanhar as cores do tema quando os ícones temáticos estão ativos.

## Sesimbra FM

Escolhe **Rádios › Portugal › Sesimbra FM › Ouvir no Pioneer**. No comando, procura **29 Sesimbra FM MP3** no Music Server. A emissão testada tem 128 kbps, 44,1 kHz e dois canais. Não foi identificada uma fonte FLAC.

## Escolher uma rádio

A app abre no separador **Ouvir**, na Mellow Mix FLAC na primeira utilização, e memoriza a última estação escolhida. Toca em **Ouvir no Pioneer** para começar. Para escolher outra estação, toca em **Rádios** na barra de navegação. Filtra por **Favoritas**, **Portugal** ou **Todas**, ou pesquisa nas rádios guardadas pelo nome. Ao tocares numa estação com reprodução ativa ou a preparar, permaneces em Rádios e podes continuar a escolher estações. Com a reprodução parada, regressas ao leitor. No tablet em modo horizontal, a navegação fica à esquerda e o conteúdo distribui-se pelo espaço disponível. O botão de formato permite escolher outra fonte quando existe uma alternativa configurada; a opção preferida é selecionada por defeito. No catálogo inicial, há 24 rádios com escolha de formato (32 fontes alternativas). Os quatro canais da Radio Paradise, The Cheese e as três rádios Naim têm FLAC, AAC e MP3. A JB Radio 2 tem FLAC e AAC, mas ambos os endereços devolveram HTTP 503 na última verificação fornecida. Não há mudança automática para um formato com perdas. Depois de começares a ouvir, a mudança de estação ou formato aplica-se automaticamente à reprodução no telemóvel ou ao controlo direto do Pioneer. Se ouvires nos dois, ambos acompanham a seleção. Com a reprodução parada, escolhe a estação e toca em Ouvir para começar. A lista MUSIC SERVER continua a apresentar uma entrada por estação, com o formato preferido.

Para ouvir no próprio telefone, escolhe **Ouvir no telemóvel**. A reprodução pode continuar com o ecrã bloqueado e pode ser pausada pelos controlos de multimédia do Android ou parada com **Parar no telemóvel**. Utiliza a mesma fonte da estação escolhida e não precisa de ligação ao Pioneer. A partilha para o Pioneer tem um controlo de paragem separado.

**Favoritas** começa com os quatro canais da Radio Paradise, JB Radio 2, The Cheese, BBC Radio 6 Music, Smooth FM, Naim Jazz, Naim Radio, Naim Classical e Rádio Bossa Nova Hits. Toca na estrela junto à estação no leitor, ou na estrela junto de uma rádio nas listas, para a acrescentar ou remover das favoritas. Uma estrela preenchida sobre um botão colorido identifica uma favorita. A estrela de contorno, com o interior vazio, permite adicionar uma rádio. Podes editar a lista sem mudar a estação que estás a ouvir. A app guarda as escolhas e a ordem das favoritas, independentemente do formato selecionado. Na lista Favoritas, com a pesquisa vazia, arrasta uma rádio pelo manípulo de pontos à direita para a colocar na posição desejada. As novas favoritas são acrescentadas ao fim da lista. Todas as 29 rádios iniciais e as rádios guardadas manualmente ou através do Radio Browser podem ser escolhidas no filtro **Todas**, mesmo que a lista Favoritas esteja vazia. O endereço da antiga Eclectic Mix identifica a emissão como Global Mix. Para Bossa Nova Hits usei Bossa Nova Brazil, uma correspondência provável que o ouvinte deve confirmar. A Chill Out Zone original e a McIntosh Music aparecem no fim da lista como encerradas. Não são enviadas ao leitor.

**Portugal** começa com Antena 1, Antena 2, Antena 3, RTP Fado, RTP África, Rádio Comercial, RFM, M80, M80 Nacional, Rádio Renascença, TSF, Rádio Observador, Smooth FM, Smooth Jazz, Rádio RIO Odemira, Cidade FM, Mega Hits e Sesimbra FM (103,9 MHz). A Smooth FM aparece nas duas secções, mas ocupa apenas uma posição no leitor.

**No Pioneer** há uma lista única com as 29 rádios iniciais, uma faixa de teste na posição 30 e as rádios que adicionares. A lista não grava nem apaga favoritos na memória do Pioneer.

## Gerir o Pioneer

No separador **Pioneer**, abre **Music Server** para disponibilizar a lista ao comando original, **Internet Radio** para ativar e configurar o proxy experimental, **Diagnóstico** para selecionar a faixa de teste local ou **Spotify Connect** para ativar o recetor experimental do Spotify. O estado da partilha está disponível também no leitor. Quando há reprodução ou partilha ativa, uma barra compacta nos outros separadores permite regressar a **Ouvir**. O botão **Parar e desligar a partilha** termina a sessão Pioneer completa.

## Descobrir rádios no Radio Browser

No separador **Rádios**, toca em **Descobrir rádios**. Podes pesquisar pelo nome, pelo país (por exemplo, Portugal ou PT) ou pelo género musical (por exemplo, jazz). Ativa **FLAC** para consultar as emissões identificadas nesse formato e alterna entre popularidade e ordem alfabética. Toca em **Mais rádios** para continuar a pesquisa.

**Guardar** confirma uma amostra da emissão, acrescenta a rádio às favoritas e seleciona-a. Quando a reprodução está ativa, a nova escolha passa para os destinos onde estás a ouvir. A app procura fontes da mesma rádio e dá preferência a FLAC. Podes escolher outro dos formatos confirmados no separador Ouvir. Se a fonte preferida falhar durante a confirmação, é apresentado um erro. As estações já reconhecidas no catálogo podem ser escolhidas diretamente, com os formatos guardados. Se a pesquisa apresentar uma emissão FLAC de uma rádio já guardada num formato com perdas, a app informa que a nova fonte não foi adicionada.

A pesquisa usa a API pública do [Radio Browser](https://www.radio-browser.info/), com servidores alternativos. As emissões importadas ficam guardadas no telemóvel e apresentam-se em Todas as rádios, nas Favoritas e em Portugal quando o país é PT. Ficam também disponíveis no MUSIC SERVER e no menu INTERNET RADIO, por ordem de adição. O teste local continua na posição 30. A estrela permite retirar uma rádio das favoritas, mantendo-a no catálogo. As rádios guardadas podem ser ouvidas mesmo quando o diretório está indisponível, desde que a emissão esteja disponível.

A app consulta os logótipos HTTPS das novas rádios e apresenta o símbolo da app quando não consegue obter a imagem. As pesquisas mostram emissões MP3, AAC ou FLAC diretas assinaladas como disponíveis pelo diretório. A confirmação de uma amostra verifica o formato e a origem pública do áudio. A resolução e a reprodução das novas emissões no Pioneer devem ser verificadas no equipamento, incluindo a limitação de LPCM a 16 bits no modo INTERNET RADIO.

## Adicionar uma rádio manualmente

No separador **Rádios**, toca em **+ (Adicionar rádio)**. Cola o endereço HTTP ou HTTPS direto da emissão, toca em **Testar emissão** e confirma o nome da rádio. Se a emissão fornecer o nome, a app preenche-o automaticamente. Podes indicar o país e escolher se a rádio fica nas favoritas (ativo por defeito). Toca em **Guardar** após a confirmação do formato.

A app aceita emissões públicas diretas em FLAC (incluindo Ogg-FLAC), AAC e MP3. A confirmação analisa uma amostra de áudio, também quando o endereço não tem uma extensão. Os endereços de páginas, listas de reprodução e formatos não suportados não podem ser guardados. Se o endereço já pertencer a uma rádio guardada, a app apresenta uma mensagem.

A rádio fica disponível em Todas as rádios, no MUSIC SERVER e no menu INTERNET RADIO, bem como nas Favoritas e em Portugal conforme as escolhas. Guardar a rádio não inicia uma reprodução. Toca no lápis junto a uma rádio manual para editar o nome, o país, as favoritas ou o endereço, ou para a eliminar. Ao substituir o endereço, confirma novamente a emissão no formato original para conservar o identificador e os marcadores. As rádios iniciais e as descobertas pelo Radio Browser conservam a gestão existente. Mantém-se a limitação de LPCM a 16 bits no modo INTERNET RADIO.

## Logótipos e música em direto

Os logótipos das rádios aparecem no leitor e no catálogo. Os das 29 rádios iniciais são incluídos no APK, pelo que a identificação visual funciona sem acesso à internet.

Durante a reprodução, o separador **Ouvir** mostra o título, o artista e, quando identificados, o álbum e a sua capa. A informação acompanha a emissão tanto no telemóvel como no Pioneer, incluindo a escolha pelo MUSIC SERVER. A app recebe os metadados da emissão e consulta os serviços em direto da Radio Paradise, BBC Radio 6 Music, Rádio Comercial, M80, Smooth FM e Cidade FM. Quando falta a capa e estão identificados o artista e a música, procura uma edição correspondente no catálogo público da Deezer. Se a rádio não fornecer informação musical ou não existir uma correspondência, aparece o logótipo da estação. A informação dos serviços em direto pode ter algum desfasamento em relação ao áudio devido à memória intermédia do leitor.

Durante a reprodução no telemóvel, toca no leitor multimédia das notificações para regressar ao separador **Ouvir**. O leitor do Android apresenta a estação e o formato, o título e o artista da música quando disponíveis, e a capa do álbum ou o logótipo da rádio. A informação continua a ser atualizada em segundo plano; os detalhes que cabem no leitor dependem da versão do Android.

## Primeiro ensaio

1. Repõe DHCP On no Pioneer se ele ainda apontar para o portátil como DNS. Desliga os servidores antigos para não confundir as listas. Não é preciso alterar o router.
2. Liga o telemóvel ao Wi-Fi de casa, na rede do leitor. Evita VPN e redes de convidados. Começa com volume baixo. Não é necessário emparelhar por Bluetooth.
3. Abre a app e toca em **Ouvir no Pioneer**. A primeira seleção é Mellow Mix FLAC. Permite as notificações se quiseres parar pela notificação. A app só inicia a partilha quando a pedes.
4. Se a reprodução não começar, deixa a app ativa. Carrega em **MUSIC SERVER** no comando do N-30 e escolhe **Radio do Pai Android › 01 Mellow Mix FLAC**. Também podes usar **Pioneer › Music Server › Ativar lista no Music Server** desde o início.
5. Se o servidor aparecer mas a emissão falhar, escolhe **30 Teste local 9 s**, depois **08 Smooth FM 103.0 AAC** e **01 Mellow Mix FLAC**. Se não aparecer, volta a abrir Music Server após 30 segundos. Confirma o Wi-Fi, o cabo e a ausência de isolamento entre dispositivos.
6. Bloqueia o ecrã, deixa tocar 15 minutos e verifica se continua a tocar. Em caso de interrupções, verifica se o Android restringe o funcionamento desta app em segundo plano. O telemóvel tem de ficar na rede durante a sessão.
7. Toca em **Parar** na notificação ou **Parar e desligar a partilha** na app. Isto fecha as ligações da app. O som já recebido pelo N-30 pode ainda tocar alguns segundos. A partilha também termina se o telefone sair do Wi-Fi ou após 15 minutos sem utilização.

## Funcionamento e limites

A app memoriza a última seleção feita no telemóvel. Toca em **Ouvir no Pioneer** para iniciar o controlo direto. Durante essa sessão, as alterações de estação e formato são enviadas automaticamente ao leitor. O catálogo do comando mantém a ordem das rádios iniciais, com a Mellow Mix FLAC em primeiro lugar, e acrescenta as novas rádios no fim. O modo direto procura um único leitor Pioneer N-30 via SSDP com AVTransport. Se o modelo não for reconhecido ou o leitor não aceitar o pedido, usa o comando. A app não liga o amplificador, não muda o volume e não confirma o som das colunas. «A enviar» significa que um cliente está a receber dados.

O servidor UPnP expõe o catálogo inicial, as rádios guardadas e o áudio na sub-rede Wi-Fi, sem autenticação. Usa-o apenas em casa. As fontes iniciais são HTTPS, exceto a Sesimbra FM e as três emissões da Naim Classical, que podem transmitir por HTTP no próprio servidor. A Rádio Observador usa agora uma fonte HTTPS. O controlo local e a transferência para o leitor usam HTTP, como no servidor anterior. A utilização de rádio dispensa credenciais e ficheiros pessoais. O Spotify Connect experimental requer uma chave pessoal, guardada no armazenamento privado da aplicação. As consultas ao Radio Browser incluem os termos e filtros que escolheste.

O serviço em primeiro plano usa a rede e mantém o processador disponível durante a sessão. O sistema pode interrompê-lo. A app usa o DNS habitual da rede. Os Favorites antigos foram reconstruídos a partir de fotografias do visor. No MUSIC SERVER e no controlo direto, o áudio conserva o formato da fonte. Para a BBC e as estações da RTP, o programa retira os segmentos AAC das listas HLS sem voltar a comprimir o áudio. No caso de Ogg-FLAC, a app retira o contentor Ogg sem voltar a comprimir o áudio.

## Compilação

Abre a pasta que contém settings.gradle.kts no Android Studio com JDK 17 e SDK 35. Usa Gradle 8.11.1, Android Gradle Plugin 8.9.2 e Kotlin 2.1.21. A compilação dispensa chaves de API. Em Windows executa gradlew.bat :app:assembleDebug. A versão 0.3 pode ser instalada sobre as versões 0.1 e 0.2 se tiveres usado os APK distribuídos nesta conversa. O resultado de uma compilação local fica em app/build/outputs/apk/debug/app-debug.apk. O APK de ensaio fornecido em separado foi montado com o compilador Kotlin e as ferramentas Android de linha de comandos. A chave de teste não faz parte deste arquivo. Para instalar uma compilação com outra assinatura é preciso remover a anterior.

## Internet Radio (experimental)

Também podes experimentar o menu original **INTERNET RADIO** do N-30. A app inclui uma adaptação em Kotlin do protocolo vTuner do [YTuner 1.2.6](https://github.com/coffeegreg/YTuner), distribuído com licença MIT. A licença está incluída no APK em `assets/YTuner-LICENSE.txt`.

1. Liga o Pixel ao Wi-Fi de casa e toca em **Pioneer › Internet Radio › Ativar Internet Radio**. A app mostra o endereço do proxy, com a porta 8080. O servidor MUSIC SERVER fica igualmente disponível.
2. No Pioneer, abre **SETUP › Network Setting › Network Configuration › Proxy Setup**. Escolhe **Use Proxy Server** e introduz o IP mostrado pela app em **Proxy Server Address** e `8080` em **Proxy Port**. Conserva o DNS habitual da rede. Se o equipamento exigir configuração manual do endereço, conserva os valores da tua rede (IP, máscara, gateway e DNS).
3. Escolhe **INTERNET RADIO › Rádio do Pai › Favoritas**, **Portugal** ou **Todas as rádios**. Existem as mesmas rádios do catálogo local, incluindo as adicionadas pelo Radio Browser e manualmente, com uma entrada por estação em Todas as rádios. A secção Favoritas acompanha as escolhas e a ordem definidas na app quando voltas a consultar a lista no Pioneer. Os marcadores que o recetor peça ao servidor ficam guardados na aplicação, na secção Marcadores.
4. Para descobrir outras rádios, abre **INTERNET RADIO › Radio Browser** e escolhe Países, Géneros, Idiomas, Mais ouvidas ou FLAC. Cada grupo apresenta até 200 registos da API, filtrados e agrupados por estação. Escolhe **Mais resultados** para continuar a explorar. As listas são guardadas durante dez minutos e atualizadas na próxima consulta. Nos recetores que suportam pesquisa por nome, também podes procurar uma rádio. Escolhe uma emissão para a ouvir. Ao adicioná-la aos Marcadores, a app confirma a emissão e guarda-a no catálogo local, disponível também em MUSIC SERVER.
5. Começa por **Diagnóstico › Teste local 9 s**, que transmite a amostra local em LPCM. De seguida testa uma emissão MP3, uma AAC e a Mellow Mix FLAC. Para FLAC de 16 bits, a app descodifica a fonte para LPCM sem recodificação com perdas. O áudio de maior profundidade deve ser ouvido através de MUSIC SERVER. A app apresenta um erro de LPCM se a fonte tiver uma profundidade incompatível.
6. Quando terminares, toca em **Parar e desligar a partilha**. Se quiseres voltar à configuração habitual do N-30, escolhe **Do Not Use Proxy Server** e repõe o DHCP em On, se o tinhas alterado. Se o IP do Pixel mudar, atualiza o proxy no Pioneer. Os favoritos locais que guardem o endereço antigo podem ter de ser recriados.

O Francisco confirmou o funcionamento do proxy, do diagnóstico LPCM e das emissões Mellow Mix FLAC, Smooth FM AAC e Sesimbra FM MP3 no N-30 físico em 21 de dezembro de 2026. Confirmou também que a navegação e a escolha de uma nova rádio pelo menu Radio Browser funcionam. Os marcadores permaneceram guardados e a reprodução continuou com o ecrã bloqueado durante o ensaio efetuado. O N-30 pode aplicar o proxy a outros serviços de Internet, que ficarão dependentes da app enquanto esta configuração estiver ativa. O servidor aceita pedidos do protocolo vTuner e caminhos locais do catálogo/UPnP, incluindo as emissões identificadas por UUID no diretório público. As ligações a emissões descobertas verificam os endereços públicos e o formato recebido. A partilha termina após 15 minutos sem utilização, incluindo navegação. O modo MUSIC SERVER e o controlo direto continuam disponíveis.

## Spotify Connect (experimental)

A compilação ARM64 com as bibliotecas de compatibilidade inclui a opção **Pioneer › Spotify Connect**. O Spotify Soloist oficial corre no próprio telefone, com o mesmo servidor MUSIC SERVER usado pelas rádios.

1. Liga o telefone e o Pioneer à rede de casa. Abre **Pioneer › Spotify Connect**.
2. Na primeira utilização, cria uma chave pessoal [Spotify Soloist](https://developer.spotify.com/dashboard/soloist) com uma conta Spotify Premium e introduz essa chave na app. Toca em **Ativar Spotify Connect**. O motor oficial é descarregado diretamente do Spotify e a chave é guardada pelo próprio motor no armazenamento privado da aplicação.
3. Na app Spotify, escolhe **Radio do Pai - Pioneer N-30** no seletor de dispositivos e inicia uma música. Escolhe a qualidade sem perdas nas definições de reprodução do Spotify. O Rádio do Pai apresenta a qualidade efetiva da fonte e aguarda a sua confirmação antes de transmitir. A opção **Permitir fontes Spotify com perdas** permite ouvir expressamente fontes Spotify com perdas, como podcasts.
4. A app tenta iniciar a reprodução no N-30 via AVTransport. Também podes usar o comando do Pioneer e escolher **MUSIC SERVER › Radio do Pai Android › Spotify**. A entrada Spotify é acrescentada ao fim da lista apenas enquanto o modo está ativo. A seleção de música, pausa e mudança de faixa é feita na app Spotify. Para conservar a amplitude das amostras, deixa o volume do Spotify a 100% e regula o volume na aparelhagem.
5. Toca em **Parar Spotify** na página Spotify Connect quando terminares. **Parar e desligar a partilha** fecha a sessão completa. A ligação Wi-Fi do telefone tem de permanecer ativa.

O áudio do Spotify é descodificado pelo Soloist para PCM e entregue ao N-30 em FLAC estéreo de 24 bits/44,1 kHz, usando subtramas verbatim para preservar as amostras. A qualidade original da fonte é apresentada separadamente. A opção preferida recusa fontes com perdas sem autorização expressa. A informação da música e a capa, quando disponível, provêm do Spotify. O telefone usa o resolvedor DNS normal do Android. O Spotify Soloist expira ao fim de 90 dias e a app tenta obter uma versão atualizada quando o motor tem 75 dias ou mais. Esta integração carece de validação de reprodução de músicas do Spotify e no Pioneer físico.

### Compilação local com Spotify

As bibliotecas ARM64 adaptadas ao Android são preparadas localmente com o script [prepare_compat.py](experiments/spotify-soloist/prepare_compat.py), usando o código e a versão Debian descritos no [ensaio de compatibilidade](experiments/spotify-soloist/README.md). Coloca o resultado em `.local-spotify/jniLibs/arm64-v8a` e os avisos de licença do Square e das bibliotecas Debian em `.local-spotify/assets/spotify-runtime-licenses`. Compila normalmente com `./gradlew :app:assembleDebug`. As bibliotecas são opcionais para a compilação. O motor proprietário do Spotify e a chave pessoal são obtidos na instalação local e ficam fora do APK e do repositório. A compatibilidade usada neste ensaio tem código de origem publicado pelo Square e pelas distribuições correspondentes, com licenças GPL/LGPL e a exceção de runtime do GCC.

## Validação do núcleo em computador

A interface usa Jetpack Compose e Material 3, com navegação inferior em ecrãs compactos e lateral em ecrãs largos. Para executar os testes da interface num emulador Android, usa `./gradlew :app:connectedDebugAndroidTest` com o emulador ligado. Os testes do ecrã utilizam ações de reprodução simuladas para verificar a seleção de estação e formato, a partilha pelo Music Server, o teste local, os controlos de paragem e a apresentação e remoção dos metadados e de uma capa de amostra. Os testes do ViewModel verificam a recriação da Activity, a atualização do estado da partilha, os eventos do Media3 durante a reprodução da amostra local e a mudança automática da emissão selecionada. Também verificam os recursos de logótipo das estações iniciais e a interpretação dos dados dos serviços públicos. Os ensaios do Radio Browser usam respostas de amostra para verificar os filtros, os formatos, a persistência, os identificadores e a atualização das listas de partilha.

Para verificar o estilo Kotlin do módulo Android, executa `./gradlew :app:ktlintCheck` (no Windows, `gradlew.bat :app:ktlintCheck`). A configuração está em `.editorconfig`. O programa autónomo em `tests/Check.kt` não pertence ao módulo Android e não é verificado por esta tarefa. Para formatar o módulo, existe `./gradlew :app:ktlintFormat`; revê as alterações antes de as guardar.

O ficheiro tests/Check.kt é um programa JVM independente. Com JDK, Kotlin e FFmpeg instalados, em Linux ou macOS, executa a partir desta pasta

```sh
k=app/src/main/java/pt/radiodopai
f=app/src/main/res/raw/teste.flac
ffmpeg -v error -y -i "$f" -c:a copy -f ogg teste.ogg
kotlinc "$k/Audio.kt" "$k/Upnp.kt" "$k/Player.kt" "$k/Streams.kt" "$k/Vtuner.kt" "$k/SpotifyAudio.kt" tests/Check.kt -include-runtime -d teste.jar
java -jar teste.jar "$f" teste.ogg saida.flac direto.flac spotify-original.pcm spotify.flac
ffmpeg -v error -y -i "$f" -f s16le original.pcm
ffmpeg -v error -y -i saida.flac -f s16le saida.pcm
cmp original.pcm saida.pcm
ffmpeg -v error -y -i spotify.flac -f s24le spotify-decodificado.pcm
cmp spotify-original.pcm spotify-decodificado.pcm
```

O teste usa a interface de loopback, um servidor HTTP e um recetor AVTransport simulados. O teste verifica também o proxy vTuner com pedidos HTTP simulados, a paginação do catálogo, marcadores, bloqueio de destinos externos e a coexistência com a lista UPnP. A comparação FFmpeg para o Spotify usa PCM estéreo sintético de 24 bits, à frequência de 44,1 kHz. Os testes instrumentados incluem a comparação de LPCM com a referência FFmpeg. A descoberta real por Wi-Fi e a compatibilidade do proxy com o N-30 físico exigem um ensaio no local.

## Validação das emissões

Em dezembro de 2026 foi possível descodificar amostras das 29 fontes após passagem pelas rotinas Kotlin. Para as nove emissões FLAC comparou-se ainda o áudio PCM da fonte e o da saída, com resultados idênticos nas amostras. Estes testes não asseguram a disponibilidade futura, a compatibilidade de cada formato no N-30 ou a estabilidade em segundo plano no Pixel.

As fontes preferidas estão na lista `stations` em `Audio.kt`, e as restantes em `alternativeStreams`. Os endereços adicionais provêm do ficheiro `RadioDoPai-streams.json` fornecido pelo Francisco, com verificação datada de 20 de dezembro de 2026. A descodificação das amostras indicada no ficheiro ainda não foi repetida nesta app ou testada nos dois equipamentos. O código de leitura de segmentos da BBC e da RTP está em Streams.kt. Não é um leitor HLS genérico. Se a rádio trocar o endereço ou o formato, atualiza a fonte e testa novamente.

## Referências para a identificação dos favoritos

- [Chill Out Zone](https://www.hiresaudio.online/chill-out-zone-plus/)
- [McIntosh Music](https://players.customchannels.net/mcintosh/index.html)
- [Rádio Bossa Nova Hits](https://www.radios.com.br/aovivo/radio-bossa-nova-hits/31002)
- [Radio Paradise](https://radioparadise.com/)

## Origem dos logótipos

Os nove logótipos vetoriais em `app/src/main/res/drawable` são VectorDrawable convertidos a partir de SVG das estações. Os 17 restantes, em `app/src/main/res/drawable-nodpi`, usam WebP, conservando as ilustrações e as versões de logótipo que só estavam disponíveis como imagem. As fontes foram consultadas em 20 de dezembro de 2026 nos sites das estações e em diretórios de rádio, incluindo o [Radio Browser](https://www.radio-browser.info/).

- [Radio Paradise (quatro canais)](https://radioparadise.com/rpassets/images/logo/logo_2022_nav_244x64.svg)
- [JB Radio 2](https://webradioguide.com/storage/stations/jbradio2.webp)
- [The Cheese](https://station.thecheese.co.nz/static/uploads/the_cheese/album_art.1716808937.png)
- [BBC Radio 6 Music](https://sounds.files.bbci.co.uk/3.7.0/networks/bbc_6music/colour_default.svg)
- [Naim Radio](https://www.hiresaudio.online/wp-content/uploads/2020/12/Naim-Radio.webp)
- [Naim Jazz](https://www.hiresaudio.online/wp-content/uploads/2020/12/Naim-Jazz.webp)
- [Naim Classical](https://www.hiresaudio.online/wp-content/uploads/2020/12/Naim-Classical.webp)
- [Bossa Nova Brazil](https://static2.mytuner.mobi/media/tvos_radios/880/bossa-nova-brazil.6b0145eb.jpg)
- [Antena 1](https://commons.wikimedia.org/wiki/File:RDP_Antena_1_2016.svg)
- [Antena 2](https://cdn-images.rtp.pt/common/img/channels/logos/color/horizontal/3-363718101410.png?w=275)
- [Antena 3](https://cdn-images.rtp.pt/common/img/channels/logos/color/horizontal/1-143718101410.png?w=275)
- [RTP Fado](https://cdn-images.rtp.pt/common/img/channels/logos/color/horizontal/1022-000919141305.png?w=275)
- [RTP África](https://www.celsoazevedo.com/files/2022/11/rdp-africa.jpg)
- [Rádio Comercial](https://radiocomercial.pt/images/svg/logoRC_black.svg?v=0.1)
- [RFM](https://rfm.pt/favicon.svg)
- [M80](https://m80.pt/images/makeover/logo-m80.svg)
- [M80 Nacional](https://radiosportugal.com/logos/small/M80_R%C3%A1dio_%E2%80%93_Portugal.webp)
- [Renascença](https://rrsite-images.azureedge.net/favicon/apple-touch-icon.png)
- [TSF](https://www.tsf.pt/assets/logos/brand-logo-tsf-stamp-white.svg?w=200)
- [Rádio Observador](https://s3.observador.pt/wp-content/uploads/2023/06/01150406/320-1-1.png)
- [Smooth FM](https://smoothfm.pt/images/logo-SFM-red.svg)
- [Smooth Jazz](https://www.celsoazevedo.com/files/2026/smooth-fm-jazz.png)
- [Rádio RIO Odemira](https://minhawebradio.com/contents/27516/avatar/xmb453e2ea36898b581380f0a72ac3675d_27516_1775041699.jpg)
- [Cidade FM](https://www.celsoazevedo.com/files/2026/cidade-fm.png)
- [Mega Hits](https://megahits.fm/favicon.svg)
- [Sesimbra FM](https://www.celsoazevedo.com/files/2026/sesimbra-fm.jpg)
