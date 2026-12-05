# Mokėjimų rizikos vertinimo sistema (SaaS)

Kursinio darbo III dalis. Organizacija per API nusiunčia mokėjimą, sistema pritaiko taisykles R1–R5,
apskaičiuoja balą ir pagal tos organizacijos slenksčius grąžina sprendimą `APPROVE`, `REVIEW` arba `BLOCK`.

- **Architektūros dokumentas (III dalis): [architekturos-dokumentas.md](architekturos-dokumentas.md)**
- Projektavimo dokumentas (I dalis): [projektavimo-dokumentas.md](projektavimo-dokumentas.md)

## Reikalingi įrankiai

| Įrankis | Versija | Kam |
|---|---|---|
| Docker Desktop | su `docker compose` | Paleidimas konteineriuose (app + PostgreSQL) |
| Java (JDK) | 21 | Testai ir paleidimas be Docker |
| Maven | nereikia diegti, naudojamas `mvnw` | |
| Spring Boot | 4.1.2 | |

## Paleidimas su Docker (pagrindinis būdas)

Paruošimas (vieną kartą):
```powershell
copy .env.example .env
```
`.env` faile galima pakeisti DB pavadinimą, naudotoją, slaptažodį ir portą.

Paleidimas viena komanda:
```powershell
docker compose up --build
```

Paleidžiami du konteineriai: `db` (PostgreSQL 17) ir `app` (Spring Boot). Konfigūracija ateina iš aplinkos kintamųjų:
`.env` → `docker-compose.yml` → `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`
(Spring Boot juos naudoja vietoje `application.properties` reikšmių). Kiekvieną kartą paleidus lentelės sukuriamos iš naujo
ir užpildomos iš `src/main/resources/data.sql`.

- Swagger: http://localhost:8080/swagger-ui/index.html
- Sustabdyti: `Ctrl+C`, tada `docker compose down`

## Paleidimas be Docker (H2 atmintyje)

```powershell
.\mvnw.cmd spring-boot:run
```
H2 konsolė: http://localhost:8080/h2-console (JDBC URL `jdbc:h2:mem:riskdb`, vartotojas `sa`, slaptažodis tuščias).

## Testai

```powershell
.\mvnw.cmd test
```
Testai naudoja H2, Docker nereikia. Laukiama: `Tests run: 29, Failures: 0`.

| Testų klasė | Ką tikrina |
|---|---|
| `RiskEngineTest` | Pagrindinis modulis: įprastas atvejis (APPROVE), ribinis atvejis (balas lygiai 40 → REVIEW), griežtesnis profilis (BLOCK) |
| `PaymentApiTest` | Neteisinga valiuta → 400 (niekas neišsaugoma), neteisingas raktas → 401, A negali perskaityti B mokėjimo → 404 |
| `AccessApiTest` | **III dalis:** INTEGRATION rolė negali keisti profilio → 403; A slenksčių pakeitimas keičia tik A sprendimą; netinkami slenksčiai → 400; tik ADMIN gali peržiūrėti savo mokėjimą; A negali pakeisti B mokėjimo → 404 |
| `R1`–`R4...RuleTest` | Kiekviena taisyklė atskirai, įskaitant ribas (pvz., 04:59 / 05:00) |
| `R5HighRiskCountryRuleTest` | **Kokybės bandymas:** nauja taisyklė R5 |

## Pavyzdiniai duomenys

| Organizacija | REVIEW nuo | BLOCK nuo |
|---|---|---|
| `ORG_A` (Shop A) | 40 | 70 |
| `ORG_B` (Shop B) | 25 | 40 |

| API raktas | Organizacija | Rolė | Gali |
|---|---|---|---|
| `demo-key-a` | ORG_A | `ADMIN` | viską: mokėjimai, `PUT /profile`, peržiūra |
| `integr-key-a` | ORG_A | `INTEGRATION` | tik siųsti ir skaityti mokėjimus |
| `demo-key-b` | ORG_B | `ADMIN` | viską |
| `integr-key-b` | ORG_B | `INTEGRATION` | tik siųsti ir skaityti mokėjimus |

Raktai yra tik demonstraciniai, ne tikri slapti raktai.

| Organizacija | Klientas | Istorija |
|---|---|---|
| ORG_A | C1 | 10 mokėjimų po 40 €, gavėjas R-12 |
| ORG_A | C2 | 8 mokėjimai po 300 € (vidurkis 300 €), gavėjas R-10 |
| ORG_B | C2 | 2 mokėjimai po 100 €, gavėjas R-50 (atskira ORG_B istorija) |

Taisyklių balai: R1 = 30, R2 = 25, R3 = 40, R4 = 15, R5 = 20 (šalis `KP`, `IR` arba `MM`). Balas daugiausia 100.

## API

| Metodas | Adresas | Rolė | Aprašymas |
|---|---|---|---|
| `POST` | `/payments` | bet kuri | Įvertinti mokėjimą |
| `GET` | `/payments/{id}` | bet kuri | Peržiūrėti savo organizacijos mokėjimą |
| `POST` | `/payments/{id}/review` | `ADMIN` | Galutinis sprendimas `REVIEW` mokėjimui: `{"decision":"APPROVE"}` arba `BLOCK` |
| `PUT` | `/profile` | `ADMIN` | Pakeisti savo organizacijos slenksčius: `{"reviewThreshold":50,"blockThreshold":80}` |

Visoms užklausoms reikia antraštės `X-API-Key`. Klaidos: 400 (neteisingi duomenys), 401 (nėra ar neteisingas raktas),
403 (rolė neleidžia), 404 (įrašo nėra arba jis priklauso kitai organizacijai).

## Demonstracijos žingsniai

Swagger lange pasirinkite metodą → *Try it out*, įrašykite `X-API-Key` ir užklausos turinį.
Prieš demonstraciją programą paleiskite iš naujo, nes kiekvienas mokėjimas įrašomas į istoriją.

**1. Įprastas mokėjimas** (`demo-key-a`):
```json
{"clientId":"C1","amount":20,"currency":"EUR","recipientId":"R-12","country":"LT","timestamp":"2026-11-10T14:30:00"}
```
Laukiama: `APPROVE`, balas 0.

**2. Ribinis atvejis** (`integr-key-a`):
```json
{"clientId":"C2","amount":1000,"currency":"EUR","recipientId":"R-77","country":"LT","timestamp":"2026-11-10T03:00:00"}
```
Laukiama: `REVIEW`, balas 40 (R2 +25, R4 +15). Įsiminkite `paymentId` (toliau **idA**).

**3. Kitas organizacijos profilis**: tas pats mokėjimas su `demo-key-b`.
Laukiama: `BLOCK`, balas 40. Įsiminkite `paymentId` (toliau **idB**).

**4. Klaida**: 2 žingsnio mokėjimas su `"currency": "XXX"`. Laukiama: `400`.

**5. Neteisingas raktas**: bet kuri užklausa su `wrong-key`. Laukiama: `401`.

**6. Izoliacija skaitant**: `GET /payments/{idB}` su `demo-key-b` → `200`; su `demo-key-a` → `404`.

**7. Rolės**: `PUT /profile` su `{"reviewThreshold":50,"blockThreshold":80}`:
- su `integr-key-a` → `403`;
- su `demo-key-a` → `200`, ORG_A slenksčiai dabar 50/80.

**8. Kliento nustatymo poveikis**: 2 žingsnio mokėjimą siųskite dar kartą, bet su `"recipientId":"R-78"` (naujas gavėjas, vėl balas 40):
- su `integr-key-a` → `APPROVE` (anksčiau buvo `REVIEW`);
- su `integr-key-b` → `BLOCK`, ORG_B nepasikeitė.

**9. Izoliacija keičiant**: `POST /payments/{idB}/review` su `{"decision":"APPROVE"}` ir `demo-key-a` → `404`.
Tas pats su `idA`: su `integr-key-a` → `403`, su `demo-key-a` → `200`, `reviewDecision: APPROVE`.

**10. Nauja taisyklė R5**: 1 žingsnio mokėjimas su `"country":"KP"` (`demo-key-a`) → balas 20, suveikė `R5_HIGH_RISK_COUNTRY`.

## Kokybės atributo bandymo pakartojimas

Atributas – palaikomumas: nauja taisyklė pridedama nekeičiant senų. Taisyklė R5 įdėta atskiru commit'u `1a6ff9a`.

1. Kas pakeista R5 commit'e (laukiama: 1 nauja klasė, 1 naujas testas, `RuleNr` ir `RiskProfile` po 3 eilutes):
   ```powershell
   git show --stat 1a6ff9a
   ```
2. Ar nepakeisti `RiskEngine`, R1–R4 ir seni testai (laukiama: tik naujas `R5HighRiskCountryRuleTest`):
   ```powershell
   git diff 42f7b35 1a6ff9a --stat -- src/main/java/com/martin/risk/engine/RiskEngine.java src/main/java/com/martin/risk/engine/rules/R1AmountSpikeRule.java src/main/java/com/martin/risk/engine/rules/R2NewRecipientRule.java src/main/java/com/martin/risk/engine/rules/R3MultiCountryRule.java src/main/java/com/martin/risk/engine/rules/R4NightLargeRule.java src/test
   ```
3. Visi testai: `.\mvnw.cmd test` → `Tests run: 29, Failures: 0`.

Rezultatai ir palyginimas su tikslu: [architekturos-dokumentas.md](architekturos-dokumentas.md#pagrindinis-kokybės-atributas).

## Pakeitimai nuo I dalies

Žr. [architekturos-dokumentas.md](architekturos-dokumentas.md#kas-pasikeitė-nuo-i-etapo-ir-kodėl).
