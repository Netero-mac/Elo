# Elo

App Android para compartilhar localização em família ou entre amigos, no estilo Life360.
Kotlin + Jetpack Compose, Firebase (login e banco em tempo real) e mapa do OpenStreetMap (grátis, sem chave).

**Baixar o APK:** https://github.com/Netero-mac/Elo/releases/download/latest/elo.apk
(o link é atualizado sozinho a cada push na `main`)

## O que ele faz

- **Círculos**: crie um grupo (Família, Namorada, Amigos…) e convide pessoas com um código de 6 letras.
- **Mapa ao vivo**: cada pessoa aparece com a foto (ou a inicial), o lugar onde está, se está parada, andando ou dirigindo, e há quanto tempo atualizou.
- **Satélite e modo noturno**: alterne entre mapa padrão e satélite (com nomes de ruas); tema claro, escuro ou automático, com mapa escuro.
- **Ficha da pessoa**: toque na pessoa para ver bateria e status, traçar a **rota até ela** (carro ou a pé), abrir no **Google Maps**, ver o trajeto do dia ou **salvar o local dela como lugar**.
- **Lugares com alerta**: cadastre Casa, Faculdade, Trabalho… com mira precisa, busca de endereço e raio a partir de 50 m. O círculo recebe aviso quando alguém chega ou sai.
- **Explorar**: guia de lugares perto de você (farmácia, mercado, restaurante, posto…) ou busca livre, com rota, Google Maps e "salvar como lugar".
- **Botão SOS**: envia um alerta com a sua localização para todos os seus círculos, com som de alarme.
- **Histórico de trajetos**: últimos 7 dias, ajustado às ruas.
- **Perfil e ajustes**: foto de perfil, nome, tema e tipo de mapa.
- **Pausar**: você pode pausar o compartilhamento a qualquer momento e continua recebendo os alertas.

Enquanto compartilha, o app mostra um aviso fixo na barra de notificações. Ninguém é rastreado sem saber:
só aparece no mapa quem entrou no círculo com o próprio celular.

### Serviços gratuitos usados

| Para quê | Serviço |
|---|---|
| Mapa padrão | OpenStreetMap |
| Mapa escuro | OpenStreetMap com filtro de cores noturno |
| Satélite e nomes de ruas | Esri World Imagery / Reference |
| Trajeto ajustado às ruas | OSRM (router.project-osrm.org) |
| Rotas de carro e a pé | routing.openstreetmap.de |
| Busca de endereços | Nominatim (OpenStreetMap) |
| Guia de lugares | Overpass API (OpenStreetMap) |

São serviços públicos de uso justo, bons para um app pessoal ou entre amigos. Para publicar na Play Store
com muita gente, o ideal é trocar por planos próprios (ex.: Mapbox, Google Maps Platform).
A foto de perfil fica no próprio Firestore (pequena, ~20 KB), porque o Firebase Storage exige o plano pago.

## Configurar o Firebase (uma vez só, ~10 min)

1. Entre em https://console.firebase.google.com e crie um projeto (pode desligar o Google Analytics).
2. Na página do projeto, toque no ícone do **Android** para adicionar um app:
   - Nome do pacote: `com.netero.elo`
   - Baixe o arquivo **google-services.json** (o resto dos passos pode pular).
3. **Authentication** › Começar › aba *Método de login* › **E-mail/senha** › Ativar › Salvar.
4. **Firestore Database** › Criar banco de dados › local `southamerica-east1 (São Paulo)` › modo de produção.
5. Ainda no Firestore, aba **Regras**: apague tudo, cole o conteúdo do arquivo [`firestore.rules`](firestore.rules) e toque em **Publicar**.

Tudo isso cabe no plano gratuito (Spark). Cada pessoa gasta em média 600 a 1.500 gravações por dia; o limite grátis é 20 mil por dia.

## Gerar o APK pelo GitHub Actions

1. Crie o repositório `Elo` no GitHub e envie esta pasta.
2. Coloque o google-services.json de um destes jeitos:
   - **Secret (recomendado):** Settings › Secrets and variables › Actions › *New repository secret*
     com o nome `GOOGLE_SERVICES_JSON` e o conteúdo inteiro do arquivo colado como valor; **ou**
   - envie o arquivo para a pasta `app/` do repositório.
3. A cada push na `main`, o Actions compila e publica o APK no link lá de cima.
   Também dá para rodar na mão em Actions › *Gerar APK* › *Run workflow*.

O APK é assinado sempre com a mesma chave (`keystore/debug.keystore`), então cada versão nova instala por cima da anterior.

> Se o repositório tiver outro nome, troque o link em `README.md` e em `Links.APK_URL`
> (`app/src/main/java/com/netero/elo/ui/Common.kt`), que vai na mensagem de convite.

## Primeiro uso

1. Instale o APK (o Android vai pedir para permitir "instalar apps desconhecidos").
2. Crie a conta, permita a localização e as notificações.
3. Crie um círculo e, no menu ⋮ › **Convidar pessoas**, mande o código.
4. Toque nos botões do aviso amarelo para o app funcionar com a tela desligada:
   - Localização: **Permitir o tempo todo** (também religa o Elo depois de reiniciar o celular);
   - Bateria: **Sem restrições**.

Em celulares Xiaomi, Samsung e Motorola, vale também ir em Configurações › Apps › Elo › Bateria e
deixar sem restrição / sem otimização, senão o sistema pode fechar o app em segundo plano.

## Como funciona por dentro

```
app/src/main/java/com/netero/elo/
├── MainActivity.kt          navegação: login › permissões › círculos › mapa
├── EloApp.kt                configura o mapa e os canais de notificação
├── data/
│   ├── Models.kt            Circle, Member, Place, CircleEvent, HistoryPoint
│   └── Repo.kt              tudo que fala com o Firebase
├── service/
│   ├── LocationService.kt   serviço em primeiro plano: GPS, bateria, lugares, histórico, alertas
│   └── BootReceiver.kt      religa o serviço quando o celular liga
├── ui/                      telas em Compose (mapa, lugares, histórico, atividade…)
└── util/                    permissões, preferências, notificações, cálculos
```

**Firestore:**

| Caminho | Guarda |
|---|---|
| `users/{uid}` | nome, e-mail, círculos da pessoa |
| `users/{uid}/points` | histórico de trajetos (apagado depois de 7 dias) |
| `invites/{código}` | qual círculo o código abre |
| `circles/{id}` | nome, código, membros |
| `circles/{id}/members/{uid}` | última localização, bateria, status, lugar atual |
| `circles/{id}/places` | lugares com raio |
| `circles/{id}/events` | chegadas, saídas e SOS |

**Detalhes:**

- Parado, o GPS é lido a cada ~1 minuto; em movimento, a cada 5–10 segundos, para o trajeto seguir as ruas.
  A posição no mapa do círculo é gravada no máximo a cada 30 s em movimento (ou a cada 3 min parado), e o
  histórico vai em lotes de até 2 minutos num documento só. Isso economiza bateria e o limite do plano grátis.
- A chegada/saída é calculada no próprio celular, com uma margem de 40 m para não ficar
  "entrando e saindo" na borda do lugar. Leituras imprecisas (mais de 150 m de erro) são ignoradas.
- Os alertas chegam pelo próprio serviço do app, que escuta os eventos do círculo. Por isso não
  precisa de Cloud Functions (que exigiriam o plano pago do Firebase).
- As regras do Firestore garantem que cada pessoa só lê dados de quem divide um círculo com ela.

## Ideias para próximas versões

- Detecção de batida de carro / queda
- Chat do círculo
- Alerta de bateria fraca para o círculo
