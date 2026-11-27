# Play listing: Breakdown Log (public app)

Status: approved by Carlos 2026-11-25. In Play Console since 2026-11-26 as
app `4973672422254804335` (package `me.carlosoliveira.logbook`, developer
account `7925053951490993252`). Done: listing en-US and pt-PT, store
settings, every App content declaration, closed track `4700192386341703491`
(groups dreamfeather-testers and testcircle-testers, 178 countries), AAB
1 (1.0.0) uploaded. Waiting: the foreground-service declaration needs a
YouTube link to the download demo (`fgs-demo.mp4` in the assets folder);
then save the closed release and send it for review.

Assets: `C:/Users/Carlos/out/breakdown-log-listing/` on Carlos's PC (icon
512 px, feature graphics en and pt, five phone screenshots per language,
1256×2511, taken 2026-11-25 on the release build with demo backups of a
factory log). Icon source:
`android/app/src/public/logo.svg`. Privacy policy:
<https://breakdown-log.pages.dev/privacy> and `/pt/privacy` (source in
`site/`, deployed to the Cloudflare Pages project `breakdown-log`).

## English (en-US, default)

- **Title (30):** Breakdown Log
- **Short description (80):** Offline logbook for breakdowns and fixes. Speak, and the form fills itself.
- **Full description:**

```
Breakdown Log keeps a record of every breakdown and every fix, by sector and machine, on your phone.

• One tab per sector: production, packaging, warehouse, or your own.
• Each entry has the machine, the type of fault, what happened, the fix, photos, when it happened and how long work stopped.
• Open breakdowns stay at the top until someone writes the fix.
• Each month folds into one line with a report: downtime by sector and the machines that broke more than once.
• A machine's history: every breakdown of one machine in one tap.
• Export to a spreadsheet that opens in Excel, with or without photos.
• Start from a template (factory, building, vehicle fleet or restaurant), then rename, add or remove sectors and fault types.

Voice, on the phone
On phones with 6 GB of memory or more, describe the breakdown out loud. Your words become text and the form fills itself, all on the phone and without a network. You check and correct before saving. Voice needs a one-time 3.3 GB download over Wi-Fi.

Private by design
No account, no ads, no tracking. Everything stays on your phone. Save a backup file to Google Drive or a computer whenever you like, and restore it on a new phone.

In English and Portuguese.
```

## Portuguese (pt-PT)

- **Title (30):** Livro de Ocorrências
- **Short description (80):** Livro de avarias e soluções sem rede. Fale, e a ficha preenche-se sozinha.
- **Full description:**

```
O Livro de Ocorrências regista cada avaria e cada solução, por sector e por máquina, no seu telemóvel.

• Um separador por sector: produção, embalagem, armazém, ou os seus.
• Cada ocorrência tem a máquina, o tipo de avaria, o que aconteceu, a solução, fotografias, quando foi e quanto tempo o trabalho parou.
• As avarias em aberto ficam no topo até alguém escrever a solução.
• Cada mês dobra-se numa linha com um relatório: tempo parado por sector e as máquinas que avariaram mais vezes.
• Histórico da máquina: todas as avarias de uma máquina num toque.
• Exporta para uma tabela que abre no Excel, com ou sem fotografias.
• Comece por um modelo (fábrica, edifício, frota de veículos ou restaurante) e depois mude, acrescente ou tire sectores e tipos de avaria.

Voz, no próprio telemóvel
Em telemóveis com 6 GB de memória ou mais, descreva a avaria em voz alta. A fala passa a texto e a ficha preenche-se sozinha, tudo no telemóvel e sem rede. Confirma e corrige antes de guardar. A voz precisa de uma descarga única de 3,3 GB por Wi-Fi.

Privado de raiz
Sem conta, sem anúncios, sem rastreio. Tudo fica no seu telemóvel. Guarde uma cópia de segurança no Google Drive ou num computador quando quiser e restaure-a num telemóvel novo.

Em português e inglês.
```

## Store settings

| Setting | Answer |
|---|---|
| App or game | App, free |
| Category | Productivity |
| Contact email | cv4ever@gmail.com |
| Website | https://breakdown-log.pages.dev |
| Privacy policy | https://breakdown-log.pages.dev/privacy |

## App content declarations

| Declaration | Answer |
|---|---|
| Ads | No ads |
| App access | All functionality available without special access |
| Content rating | Questionnaire: utility / productivity, no violence, no user-to-user content, no sharing of location, no purchases |
| Target audience | 18 and over |
| News app | No |
| Data safety | No data collected, no data shared. Data is not sent off the phone by the app; backups and exports go only where the person chooses. The phone's own speech recognizer (per-field microphone without the voice models) is an Android system service, not part of the app |
| Government app / financial features / health | No |
| Foreground service | `dataSync`: the 3.3 GB voice model download with a progress notification, started by the person |

## Release path

1. Create the app in Play Console: name "Breakdown Log", default language
   English (United States), app, free. Enable Play App Signing with the
   upload key `~/.android-keys/logbook-upload.jks` (upload certificate
   SHA-256 `00:17:9F:67:20:42:3C:3E:57:64:02:49:FA:95:FC:E7:7B:C8:EB:8F:B4:F7:E7:28:84:62:A8:87:3D:57:6E:D5`).
2. Store listing en-US and pt-PT as above, assets from the folder above.
3. App content declarations as above.
4. Closed testing track with the Google Group used for Dreamfeather's
   closed test as testers; upload `app-public-release.aab`; send for review.
5. After 12 testers have stayed opted in for 14 days, apply for production
   access from the Dashboard and promote the tested build.
