# Architektūros dokumentas

**Projektas**  Mokėjimų rizikos vertinimo sistema (SaaS). Ja naudojasi organizacijos, kurios priima mokėjimus (pvz., internetinės parduotuvės). Organizacijos serveris per API nusiunčia mokėjimą, o sistema pritaiko taisykles R1–R5, apskaičiuoja rizikos balą ir pagal tos organizacijos slenksčius grąžina sprendimą `APPROVE`, `REVIEW` arba `BLOCK`. Organizacijos administratorius gali keisti savo slenksčius ir priimti galutinį sprendimą dėl `REVIEW` mokėjimų.

I dalies projektavimo dokumentas: [projektavimo-dokumentas.md](projektavimo-dokumentas.md).

## Projektavimas galutinėje sistemoje

**Naudotojo veiksmas**  Organizacijos ORG_A integracija (parduotuvės serveris, raktas `integr-key-a`) siunčia mokėjimą `POST /payments`:
`{"clientId":"C2","amount":1000,"currency":"EUR","recipientId":"R-77","country":"LT","timestamp":"2026-11-10T03:00:00"}`.
Pagrindinis modulis `RiskEngine` jį įvertina kartu su III dalies sprendimu: organizacija ir rolė nustatomos iš API rakto, o slenksčiai imami iš tos organizacijos nustatymų DB (juos keičia ORG_A ADMIN per `PUT /profile`). Rezultatas: `{"decision":"REVIEW","score":40,"triggeredRules":[R2_NEW_RECIPIENT 25, R4_NIGHT_LARGE 15]}`. Tas pats mokėjimas su ORG_B raktu duoda `BLOCK`, nes ORG_B slenkstis griežtesnis (25/40). ORG_A administratoriui pakeitus slenksčius į 50/80, toks pat ORG_A mokėjimas gauna `APPROVE`, o ORG_B rezultatas nesikeičia.

### Sistemos schema

```mermaid
flowchart LR
    U["ORG_A integracija<br/>raktas integr-key-a"] -->|"1. POST /payments<br/>X-API-Key + mokėjimas"| C["PaymentController"]
    C --> PS["PaymentService.evaluate"]
    PS -->|"2. raktas"| AS["AccessService.authenticate"]
    AS -->|"SELECT api_key"| DB[("PostgreSQL<br/>api_key, organization,<br/>payment_record")]
    AS -->|"3. ORG_A, INTEGRATION"| PS
    PS -->|"4. slenksčiai ORG_A"| DB
    PS --> CC["ClientContextService.build"]
    CC -->|"5. kliento istorija tik ORG_A"| DB
    PS -->|"6. Payment + ClientContext + RiskProfile"| E["RiskEngine.evaluate"]
    E -->|"kiekvienai taisyklei matches()"| R["RiskRule R1..R5"]
    E -->|"7. balas + sprendimas pagal slenksčius"| PS
    PS -->|"8. INSERT payment_record"| DB
    PS -->|"9. decision, score, triggeredRules"| U
    A["ORG_A ADMIN<br/>raktas demo-key-a"] -->|"PUT /profile 50/80"| PC["ProfileController<br/>ProfileService.update"]
    PC -->|"rolė ADMIN, UPDATE organization ORG_A"| DB
```

| Komponentas schemoje | Atsakomybė šiame scenarijuje | Vieta galutiniame kode |
| --- | --- | --- |
| PaymentController | Priima HTTP užklausą, `@Valid` patikrina mokėjimą (neteisingas → 400), perduoda raktą ir mokėjimą servisui | `api/PaymentController.java`, `evaluate()` |
| AccessService | Pagal `X-API-Key` randa raktą DB ir grąžina organizaciją bei rolę (nėra rakto → 401). `requireRole()` tikrina rolę (netinka → 403) | `service/AccessService.java`, `authenticate()`, `requireRole()` |
| PaymentService | Koordinuoja veiksmą: konvertuoja sumą į EUR, paima organizacijos slenksčius, sukuria `RiskProfile`, iškviečia variklį, išsaugo rezultatą. `get()` ir `review()` ieško įrašo tik rakto organizacijoje | `service/PaymentService.java`, `evaluate()`, `get()`, `review()` |
| ClientContextService | Iš tos pačios organizacijos istorijos suskaičiuoja kliento 30 d. vidurkį, 90 d. gavėjus ir 10 min. šalis | `service/ClientContextService.java`, `build()` |
| RiskEngine | **Pagrindinis modulis.** Pereina per visas `RiskRule`, sudeda suveikusių taisyklių balus (max 100) ir pagal profilio slenksčius parenka sprendimą | `engine/RiskEngine.java`, `evaluate()`, `decide()` |
| RiskRule R1–R5 | Kiekviena taisyklė atskira klasė, atsakanti tik į klausimą „ar suveikiau?“ | `engine/RiskRule.java`, `engine/rules/R1…R5*.java` |
| RiskProfile | Taisyklių balai ir organizacijos slenksčiai; konstruktorius tikrina `review < block` | `engine/RiskProfile.java` |
| ProfileService | Tik ADMIN rolei leidžia pakeisti savo organizacijos slenksčius | `service/ProfileService.java`, `update()` |
| PostgreSQL | Saugo raktus su rolėmis, organizacijų nustatymus ir mokėjimų istoriją. Testuose ir be Docker – H2 | `docker-compose.yml`, `data/*.java`, `src/main/resources/data.sql` |

**Pasirinkimas ir jo pagrindimas**  Svarbiausias sprendimas – sąsaja `RiskRule` ir `RiskEngine`, kuris gauna `List<RiskRule>` per konstruktorių (`engine/RiskEngine.java`). Variklis nežino, kokios taisyklės egzistuoja; Spring surenka visas `@Component` taisykles į sąrašą. Tai **atvirumo / uždarumo principas (OCP)**: nauja taisyklė pridedama nauja klase, nekeičiant variklio ir senų taisyklių (įrodyta pridedant R5, žr. kitą skyrių). Antras principas – **priklausomybių inversija (DIP)**: variklis priklauso nuo abstrakcijos `RiskRule`, ne nuo konkrečių klasių, todėl kiekvieną taisyklę galima testuoti atskirai. Organizacijos skirtumai (slenksčiai) nėra kode – jie paduodami kaip `RiskProfile` duomenys, todėl tas pats variklis aptarnauja visas organizacijas. Prieigos patikros sukeltos į vieną klasę `AccessService` (**vienos atsakomybės principas**), todėl nauja rolė ar patikra keičiama vienoje vietoje.

**Nedidelis pakeitimas ir testas**  Pvz., į R5 didelės rizikos šalių sąrašą įtraukti Siriją. Keisčiau tik `engine/rules/R5HighRiskCountryRule.java` konstantą `HIGH_RISK_COUNTRIES` (pridėčiau `"SY"`). Testas `R5HighRiskCountryRuleTest`: mokėjimas su `country = "SY"` → `matches()` grąžina `true`, o variklis duoda balą 20 ir `R5_HIGH_RISK_COUNTRY` suveikusių taisyklių sąraše; mokėjimas su `"LT"` – vis dar `false`.

Per gynimą paleidžiami visi testai `.\mvnw.cmd test` (29 testai). II dalies testai (`RiskEngineTest`, `PaymentApiTest`, `R1`–`R4…RuleTest`) praeina nepakeisti – pagrindinė funkcija tebeveikia. III dalies sprendimą tikrina `AccessApiTest` (rolės, nustatymo poveikis, izoliacija keičiant) ir `R5HighRiskCountryRuleTest` (kokybės atributas).

## Pagrindinis kokybės atributas

**Atributas ir įgyvendintas sprendimas**  Palaikomumas: naują taisyklę galima pridėti nekeičiant esamų (I dalies 4 skyrius). Tai svarbu sistemą prižiūrinčiam žmogui, nes sukčiavimo būdai keičiasi ir taisyklių nuolat daugės, o seno kodo keitimas gali sugadinti taisykles, kurios jau veikia visoms organizacijoms. Sprendimas: kiekviena taisyklė yra atskira klasė su sąsaja `RiskRule`, `RiskEngine` gauna jų sąrašą ir nežino konkrečių taisyklių, o balai laikomi `RiskProfile.DEFAULT_POINTS`. Bandymui pridėta taisyklė `R5_HIGH_RISK_COUNTRY` (+20, jei mokėjimas iš šalies sąraše `KP`, `IR`, `MM`).

**Pakartojamas bandymas**  Sąlygos: R5 įdėta atskiru commit'u `1a6ff9a`, prieš jį visi 26 testai praėjo (commit `42f7b35`).
1. `git show --stat 1a6ff9a` – kurie failai ir kiek eilučių pakeista.
2. `git diff 42f7b35 1a6ff9a --stat -- src/main/java/com/martin/risk/engine/RiskEngine.java src/main/java/com/martin/risk/engine/rules/R1AmountSpikeRule.java src/main/java/com/martin/risk/engine/rules/R2NewRecipientRule.java src/main/java/com/martin/risk/engine/rules/R3MultiCountryRule.java src/main/java/com/martin/risk/engine/rules/R4NightLargeRule.java src/test` – senų klasių ir senų testų pakeitimai (turi būti tik naujas testų failas).
3. `.\mvnw.cmd test` – visi testai.

| Sėkmės kriterijus | Faktinis rezultatas | Išvada ir įrodymas |
| --- | --- | --- |
| 1 nauja taisyklės klasė | `R5HighRiskCountryRule.java` (27 eil.) | Pasiekta, `git show --stat 1a6ff9a` |
| ≤ 5 pakeistos konfigūracijos eilutės | 4: `RuleNr` (+1 reikšmė, kablelis) ir `RiskProfile.DEFAULT_POINTS` (+1 įrašas, kablelis) | Pasiekta, `git show --stat 1a6ff9a` rodo po `3 +-` šiuose failuose |
| 0 pakeistų eilučių `RiskEngine` ir R1–R4 | 0 – šie failai commit'e nepakeisti | Pasiekta, 2 žingsnio `git diff` jiems tuščias |
| Visi ankstesni testai praeina be pakeitimų | 26 / 26 praeina; seni testų failai nepakeisti | Pasiekta, `.\mvnw.cmd test` |
| ≥ 2 nauji R5 testai | 3 nauji testai praeina (KP suveikia, LT ne, variklis su R5 duoda 20 balų) | Pasiekta, `R5HighRiskCountryRuleTest`; iš viso `Tests run: 29, Failures: 0` |

Tikslas pasiektas visais kriterijais. Spring pats aptiko naują `@Component` ir įtraukė jį į variklio taisyklių sąrašą, todėl R5 veikia ir per API.

## SaaS veikimas ir paleidimas

**Prisijungimas ir klientų izoliacija**  Kiekviena užklausa turi antraštę `X-API-Key`. `AccessService.authenticate()` randa raktą lentelėje `api_key` ir iš jo sužino organizaciją ir rolę; organizacijos identifikatoriaus užklausoje nėra, todėl jo negalima pakeisti. Skaitant ir keičiant pagal id naudojama `PaymentRecordRepository.findByIdAndOrganizationId(id, organizacijaIšRakto)` (`PaymentService.get()` ir `review()`). Kai ORG_A naudotojas nurodė ORG_B mokėjimo id: `GET /payments/{id}` → **404**, `POST /payments/{id}/review` → **404**, o įrašas DB liko nepakeistas. Svetimas įrašas tiesiog nerandamas, todėl net neatskleidžiama, kad toks id egzistuoja. Testai: `PaymentApiTest.orgACannotReadOrgBPayment`, `AccessApiTest.orgACannotChangeOrgBPayment`.

**Rolės**  Kiekviena organizacija turi du raktus: `INTEGRATION` (parduotuvės serveris, siunčia ir skaito mokėjimus) ir `ADMIN` (rizikos vadovas, dar gali keisti profilį ir priimti `REVIEW` sprendimą). Rolė tikrinama `AccessService.requireRole(key, Role.ADMIN)`, kuri kviečiama `ProfileService.update()` ir `PaymentService.review()`. `PUT /profile` su `integr-key-a` → **403**, slenksčiai nepasikeičia; su `demo-key-a` (ADMIN) → **200**. Testai: `AccessApiTest.integrationRoleCannotChangeProfile`, `adminCanReviewOwnPaymentButIntegrationCannot`.

**Kliento konfigūracija**  ORG_A ADMIN pakeitė slenksčius iš 40/70 į 50/80 (`PUT /profile`). To paties tipo mokėjimas (balas 40): prieš pakeitimą ORG_A → `REVIEW`, po pakeitimo ORG_A → `APPROVE`, ORG_B → `BLOCK` (kaip ir prieš tai), ORG_B slenksčiai DB liko 25/40. Pakeitimas paveikė tik A, nes `ProfileService` keičia tik rakto organizacijos eilutę, o `PaymentService.evaluate()` kiekvienam mokėjimui ima tos organizacijos slenksčius. Testas: `AccessApiTest.profileChangeAffectsOnlyOwnOrganization`.

**API užklausa**  `POST /payments` gauna viską, ko reikia, iš pačios užklausos ir DB: raktą iš antraštės, mokėjimą iš turinio, organizaciją, rolę ir slenksčius iš lentelių `api_key` ir `organization`, kliento istoriją iš `payment_record`. Serveris nesaugo sesijų ir ankstesnių užklausų duomenų savo atmintyje (nėra statinių kešų ar sesijos objektų); rezultatas iškart įrašomas į PostgreSQL. Todėl tą pačią užklausą galėtų aptarnauti bet kuris kitas programos procesas, prijungtas prie tos pačios DB, ir jis gautų tą patį rezultatą.

**Vietinis paleidimas**  Paruošimas (README skyrius „Paleidimas su Docker“): įdiegti Docker Desktop ir `copy .env.example .env`. Tada viena komanda `docker compose up --build`. `Dockerfile` dviem etapais surenka jar ir paleidžia jį JRE atvaizde; `docker-compose.yml` paleidžia `db` (PostgreSQL 17) ir `app`. Reikšmės iš `.env` (`DB_NAME`, `DB_USER`, `DB_PASSWORD`, `APP_PORT`) per compose patenka į konteinerių aplinkos kintamuosius `POSTGRES_*` ir `SPRING_DATASOURCE_URL/USERNAME/PASSWORD`, kuriuos Spring Boot naudoja vietoje `application.properties` reikšmių. Kodo ar jar keisti nereikia.

## Architektūros dokumentas ir AI

### Kas pasikeitė nuo I etapo ir kodėl

**Pradinis projektas**  [projektavimo-dokumentas.md](projektavimo-dokumentas.md), 2, 3, 5 ir 7 skyriai.

| I etapo planas | Galutinis sprendimas | Pakeitimo priežastis ir pasekmė |
| --- | --- | --- |
| Vaidmenys neįeina į apimtį, vienas API raktas organizacijai | Lentelė `api_key`: keli raktai organizacijai, kiekvienas su role `ADMIN` arba `INTEGRATION` | III etapas reikalauja parodyti veiksmą, leidžiamą vienai rolei ir draudžiamą kitai. Pasirinkau rolę prie rakto, o ne naudotojų paskyras ir JWT, kad liktų I etapo idėja „tik API raktai“. Pasekmė: viena nauja lentelė, API sutartis nepasikeitė, seni testai praėjo |
| Svetimi duomenys – 403 | 404 | Užklausa filtruoja pagal organizaciją, todėl svetimas įrašas nerandamas; taip neatskleidžiama, kad id egzistuoja. 403 naudojamas netinkamai rolei |
| Profilyje keičiami balai, taisyklių įjungimas ir slenksčiai | `PUT /profile` keičia tik slenksčius; balai bendri `RiskProfile.DEFAULT_POINTS` | Užteko vieno nustatymo kliento skirtumui parodyti. `RiskProfile` jau priima balų žemėlapį, todėl balų keitimas organizacijai būtų nedidelis išplėtimas |
| Atskiri `ProfileService`, `DecisionService`, `ReviewService`, peržiūros eilė `ReviewItem` su komentaru | Sprendimas `RiskEngine.decide()`; peržiūra – `PaymentService.review()` ir laukas `PaymentRecord.reviewDecision`; atsirado `AccessService` | Mažiau klasių tam pačiam elgesiui. Atskira eilė nebuvo būtina keitimo pagal id izoliacijai parodyti. Eilės sąrašo (`GET /reviews`) ir komentarų nėra |
| PostgreSQL, testams H2 | II etape H2, III etape PostgreSQL per Docker, testams ir paleidimui be Docker – H2 | Prototipas turėjo pasileisti be papildomų įrankių; III etapui reikėjo konteinerių ir duomenų ne serverio proceso atmintyje |
| API raktai DB kaip maišos | Demonstraciniai raktai atviru tekstu | Kursinio darbo supaprastinimas; tikroje sistemoje saugotume maišą |
| Kokybės atributas – palaikomumas, R5 eksperimentas | Įgyvendinta kaip planuota, tikslas pasiektas | Atributas ir kriterijai nekeisti |

### AI panaudojimas

| Įrankis ir užduotis | Kas sugeneruota ir panaudota | Ką atmetėte ar perrašėte ir kodėl | Kaip patikrinote |
| --- | --- | --- | --- |
| Claude (I etapas): idėja ir projektavimo dokumentas | Žr. I etapo dokumento 6 skyrių | Atmesta AI funkcija sistemoje, „Spring Security“ su JWT | Žr. I etapo dokumentą |
| Claude (II etapas): užuominos ir pseudokodas | Struktūros ir testų idėjos; kodą rašiau pats | Taisiau ribines sąlygas pagal savo scenarijus | 21 testas, rankinis balų perskaičiavimas |
| Claude Code (III etapas): rolių sprendimas | Pasiūlė lentelę `app_user` su rolėmis ADMIN / ANALYST | Atmečiau „naudotojų“ modelį, nes I etape apsibrėžiau tik API raktus; pasirinkome `api_key` su rolėmis ADMIN / INTEGRATION, kuris atitinka mano SaaS idėją (integracija siunčia mokėjimus, administratorius keičia nustatymus) | Seni testai praėjo be pakeitimų, nauji `AccessApiTest` |
| Claude Code (III etapas): kodas `AccessService`, `PUT /profile`, peržiūra, testai | Pradėjau `AppUser` klasę pats, Claude ištaisė klaidas (nesikompiliuojantis repozitorijos metodas, neteisingas grąžinamas tipas, didžioji raidė lauko pavadinime) ir mano prašymu parašė likusį kodą bei testus | Peržiūrėjau kiekvieną klasę ir paprašiau paaiškinti duomenų kelią, organizacijos paiešką per raktą ir kodėl seni testai praėjo | `.\mvnw.cmd test` – 26, vėliau 29 testai; rankiniai bandymai per Swagger |
| Claude Code (III etapas): Docker, R5, šis dokumentas | `Dockerfile`, `docker-compose.yml`, `.env.example`, R5 klasė ir testai, dokumento juodraštis | R5 įdėjau atskiru commit'u, kad bandymas būtų pakartojamas; dokumentą peržiūrėjau ir pataisiau | `docker compose up --build` – programa prisijungė prie PostgreSQL, `POST /payments` grąžino `REVIEW` 40, `PUT /profile` su integracijos raktu – 403; `git show --stat` R5 commit'ui |

**AI kaip sistemos funkcija**  Sistemoje AI nenaudojamas. Sprendimus priima deterministinės taisyklės, todėl tas pats mokėjimas su ta pačia istorija visada gauna tą patį rezultatą, o kiekvieną sprendimą galima paaiškinti suveikusiomis taisyklėmis.
