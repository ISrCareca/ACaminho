# ACaminho — App TVDE

O **ACaminho** é um projeto desenvolvido no âmbito da unidade curricular de Laboratório de Programação. Consiste numa aplicação Android para o setor TVDE, com funcionalidades destinadas a passageiros, motoristas e administradores.

O objetivo é centralizar a experiência de utilização numa única plataforma, simplificando a gestão de viagens e disponibilizando ferramentas de acompanhamento e análise da atividade dos motoristas.

**Tecnologias utilizadas:**
- Android nativo
- Kotlin
- Jetpack Compose
- Firebase Authentication
- Cloud Firestore
- Mapa OpenStreetMap (osmdroid) e localização do dispositivo
- Arquitetura MVVM

Referência visual dos ecrãs: `docs/mockup.png`.

## Estado do projeto

**Sprint 1 (concluído)**

- Estrutura inicial do projeto, tema e navegação.
- Registo e início de sessão com email e palavra-passe.
- Escolha do tipo de utilizador: Passageiro ou Motorista.
- Armazenamento dos perfis no Cloud Firestore.
- Encaminhamento dos utilizadores de acordo com o respetivo papel (PASSENGER, DRIVER ou ADMIN).
- Interruptor de estado Online/Offline do motorista, com persistência no Firestore.

**Sprint 2 (atual)**

- US02 Pedido de viagem: origem e destino por morada ou pela localização atual, validação dos campos, estimativa de preço (`domain/FareCalculator.kt`) com os km e minutos do percurso por estrada, e confirmação antes de pedir.
- US09 Mapa: mapa OpenStreetMap com recolha (verde), destino (vermelho), posição do motorista (azul) e o percurso por estrada calculado pelo OSRM, no ecrã do passageiro e do motorista (`ui/map/TripMap.kt`).
- US03 Pedidos para o motorista: lista em tempo real com a distância até à recolha, ordenada pela mais próxima e com filtro de distância máxima. A aceitação é feita numa transação, por isso dois motoristas não ficam com a mesma viagem.
- US04 Estados da viagem: aceite, motorista chegou, em curso, concluída e cancelada, sempre com confirmação. O passageiro só cancela enquanto ninguém aceitou; o motorista cancela antes de iniciar.
- US05 Veículo do motorista (marca, modelo, ano, matrícula e fotografia por URL).
- US06 Avaliações de 1 a 5 no fim da viagem, uma por participante.
- Testes unitários, testes instrumentados e testes das regras do Firestore (ver abaixo).

Limitações conhecidas:

- O percurso vem do servidor público de demonstração do OSRM, que não tem garantias de serviço. Se não responder, a app usa a distância em linha reta com um fator de desvio (x1,3) e o mapa mostra uma linha tracejada entre os dois pontos.
- Se o passageiro sair da conta antes de a viagem terminar, deixa de ver essa viagem e não a consegue avaliar (o histórico de viagens fica para o Sprint 3).
- Os ganhos do motorista aparecem como "-" porque pertencem à US07 (Sprint 3).

**Sprint 3 (planeado):** US07 ganhos e relatórios, US08 suporte e US10 administração.

## Como executar o projeto

### Pré-requisitos

- Android Studio (versão recente).
- JDK 17. O JDK que vem com o Android Studio mais recente não serve para o Gradle 8.14 com AGP 8.7; em **Settings > Build Tools > Gradle > Gradle JDK** escolhe um JDK 17.
- Emulador Android com imagem **Google Play** (para as moradas e a localização) ou telemóvel com Android 8 ou superior.
- Projeto Firebase configurado (ou o Firebase Emulator, ver "Testar localmente com o emulador").

### Configuração do Firebase

1. Acede à [Firebase Console](https://console.firebase.google.com/) e cria um projeto.
2. Adiciona uma aplicação Android com o seguinte identificador:

   `pt.kaminho.app`

3. Descarrega o ficheiro `google-services.json`.
4. Coloca o ficheiro na pasta `app/` do projeto.
5. Em **Authentication > Sign-in method**, ativa o método **Email/Password**.
6. Em **Firestore Database**, cria a base de dados.
7. Em **Firestore Database > Rules**, cola o conteúdo de `firestore.rules` e carrega em **Publish**. Sem esta publicação a app nova é recusada ao criar ou aceitar viagens: as regras antigas deixavam qualquer sessão escrever em `trips`.

### Mapa e moradas

- O mapa usa dados do OpenStreetMap através do osmdroid: não precisa de chave de API nem de conta de faturação.
- Os mosaicos vêm dos servidores públicos do OpenStreetMap, que têm uma [política de utilização](https://operations.osmfoundation.org/policies/tiles/) para uso leve. Serve para o projeto e demonstração; uma app em produção deve usar um fornecedor de mosaicos próprio.
- A pesquisa de moradas usa o Geocoder do Android (Google Play Services), sem chave. Num emulador deve usar-se uma imagem Google APIs / Google Play.
- O percurso por estrada usa o [OSRM](https://project-osrm.org/) (`data/geo/RoutingService.kt`), também sem chave. O pedido tem um limite de poucos segundos e, se falhar, a estimativa continua a funcionar em linha reta.

### Executar a aplicação

1. Abre o Android Studio.
2. Seleciona **File > Open** e escolhe a pasta do projeto.
3. Aguarda pela sincronização do Gradle.
4. Seleciona um emulador ou dispositivo Android.
5. Executa a aplicação através de **Run**.

Este Run usa a Firebase real do `google-services.json`. Não usa o emulador local, por isso os dados aparecem na consola. As contas `passageiro@acaminho.pt` e `motorista@acaminho.pt` não existem nessa Firebase.

Para instalar no telemóvel:

1. Gera o APK com `gradlew assembleDebug`, sem `-PusarEmulador`. O ficheiro fica em `app/build/outputs/apk/debug/app-debug.apk`.
2. Copia-o para a pasta Downloads do telemóvel.
3. Abre o APK e confirma a instalação. Se o Android recusar, apaga a app antiga (foi assinada com outra chave) e tenta outra vez.

O telemóvel precisa de Android 8 ou superior, Google Play Services, internet e permissão de localização.

## Testar localmente com o emulador

Para testar sem mexer na Firebase real usamos o Firebase Emulator Suite (Auth e Firestore). O Firebase CLI é só uma ferramenta de apoio para arrancar o emulador e precisa do Node.js 18 ou superior; o código do projeto e os testes são todos em Kotlin.

1. Arrancar o emulador na raiz do projeto (precisa de Java 17 no PATH):

   ```
   npx firebase-tools@13.35.1 emulators:start --only auth,firestore --project demo-acaminho
   ```

2. Arrancar o emulador Android (AVD) no Android Studio.
3. Criar os dados de demonstração (contas, veículo e um pedido no Porto):

   ```
   gradlew connectedDebugAndroidTest -PusarEmulador=true -Pandroid.testInstrumentationRunnerArguments.class=pt.kaminho.app.SeedDadosDemo -Pandroid.testInstrumentationRunnerArguments.seed=true
   ```

4. Instalar a app ligada ao emulador:

   ```
   gradlew installDebug -PusarEmulador=true
   ```

Com `-PusarEmulador=true` a app usa o projeto `demo-acaminho` no endereço `10.0.2.2` (o computador visto a partir do AVD) e não precisa do `google-services.json`. Sem a flag usa a Firebase real.

Contas de demonstração (só existem no emulador):

| Papel | Email | Palavra-passe |
|---|---|---|
| Passageiro | passageiro@acaminho.pt | demo1234 |
| Motorista (Toyota Corolla, online) | motorista@acaminho.pt | demo1234 |
| Passageiro com pedido feito | passageiro2@acaminho.pt | demo1234 |

Os dados do emulador perdem-se quando é desligado. Para guardar um estado pronto para a demo: arrancar com `--export-on-exit=./dados-demo` e da próxima vez com `--import=./dados-demo`.

No emulador Android a localização pode ser definida em **Extended controls > Location**.

Para a demonstração chega um emulador e uma conta de cada vez. Origem `Rua da Trindade, Porto`, destino `Casa da Musica, Porto`: o passageiro vê o preço e o mapa, confirma o pedido e sai; o motorista entra, vê a distância, aceita, mostra o mapa e avança chegou, iniciar e concluir. Convém escrever a morada completa. "Trindade, Porto" sozinho pode cair fora da cidade.

## Testes

| Tipo | Onde | Como correr |
|---|---|---|
| Unitários (JVM) | `app/src/test` | `gradlew testDebugUnitTest` |
| Cobertura (JaCoCo) | `app/build/reports/jacoco` | `gradlew jacocoTestReport` |
| Instrumentados e regras do Firestore | `app/src/androidTest` | emulador Firebase e AVD ligados, depois `gradlew connectedDebugAndroidTest` |

- Os unitários testam as regras de negócio (`domain/`) e os ViewModels com repositórios falsos (`fakes/Fakes.kt`), sem Android nem rede.
- `RegrasFirestoreTest` testa o `firestore.rules` no emulador com vários utilizadores ao mesmo tempo (passageiros e motoristas).
- `TripRepositoryIntegrationTest` testa os repositórios reais contra o emulador, incluindo dois motoristas a aceitar o mesmo pedido.
- `ConfirmDialogTest` é um teste de interface com Compose UI Test.
- Os nomes dos testes começam pela user story (`US03_...`).
- O GitHub Actions (`.github/workflows/testes.yml`) corre os testes unitários e a cobertura em cada push. Os instrumentados precisam do AVD e correm localmente.

Nota para Windows: se a pasta do projeto tiver acentos e o Gradle falhar a correr os testes, usar uma letra de unidade, por exemplo `subst K: "C:\caminho\para\ACaminho-main"` e correr os comandos a partir de `K:\`.

## Estrutura do projeto

```text
app/src/main/java/pt/kaminho/app/
├── data/
│   ├── model/        # Modelos: User, Driver, Vehicle, Place e Trip
│   ├── repository/   # Interfaces e implementações: Auth, Driver, Trip, Vehicle, TripRating, Geocoding, Location e Route
│   ├── geo/          # RoutingService: pedidos ao OSRM (percurso por estrada)
│   ├── pricing/      # TripPricing: receita e margem do motorista, para a US07 (Sprint 3)
│   └── firebase/     # Tratamento de erros do Firebase
├── domain/           # Regras sem Android: FareCalculator, TripRules, NearbyRequests, validadores e RatingRules
├── navigation/       # Navegação e encaminhamento por perfil
├── ui/
│   ├── auth/         # Autenticação
│   ├── passenger/    # Interface do passageiro
│   ├── driver/       # Interface do motorista
│   ├── admin/        # Interface de administração
│   ├── map/          # TripMap (osmdroid)
│   ├── components/   # Componentes reutilizáveis (ConfirmDialog, TripRatingCard, ...). MockupChrome fica para o Sprint 3
│   └── theme/        # Tema e estilos
├── viewmodel/        # Auth, Driver, Passenger, Vehicle e TripRating ViewModels
├── ACaminhoApp.kt    # Liga ao Firebase Emulator quando a app é compilada com -PusarEmulador=true
└── MainActivity.kt
```

Os ViewModels recebem os repositórios pelo construtor (com valores por defeito para o Firebase), o que permite testá-los com repositórios falsos.

## Diferenças face ao planeado no Sprint 1

- Mapa com OpenStreetMap/osmdroid em vez de Google Maps ou Mapbox: é grátis e não precisa de chave nem de faturação (no Sprint 1 o fornecedor estava por avaliar).
- Moradas com o Geocoder do Android, localização com o Play Services Location e percurso com o OSRM.
- Base de dados NoSQL (Firestore) em vez do modelo relacional do Sprint 0, como já tinha sido decidido no Sprint 1. Não há API REST; a app fala diretamente com o Firebase e a segurança está no `firestore.rules`.
- Os IDs são as Strings geradas pelo Firebase e não inteiros.
- A viagem tem campos novos: `createdAt`, `distanceKm` e `durationMin`.

## Notas importantes

- O ficheiro `google-services.json` não deve ser publicado no repositório Git.
- O projeto necessita de configuração Firebase para funcionar corretamente (ou do emulador, como acima).
- O perfil de administrador não está disponível através do registo normal da aplicação. A atribuição desse papel deve ser efetuada por um processo administrativo controlado e seguro.
- As funcionalidades identificadas como planeadas ainda não devem ser consideradas implementadas.

## Equipa

**Grupo K — ACaminho**

A função de Scrum Master é rotativa, sendo atribuída a um elemento diferente em cada sprint.

| Sprint | Scrum Master |
|---|---|
| Sprint 0 | Gabriel Costa |
| Sprint 1 | Simão Cerejo |
| Sprint 2 | Diogo Pereira |
| Sprint 3 | Gabriel Rocha |

**Equipa de desenvolvimento:**
- Gabriel Costa
- Simão Cerejo
- Gabriel Rocha
- Diogo Pereira
