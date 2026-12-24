# AeroPhone Cockpit 2.3.0

Android flight-support application for the Piaggio P.180 Avanti II PT6A-66B.

## Changes in 2.0.2
- Restored optional gust input in Crosswind; sustained and gust components are calculated and displayed separately.
- Added Flight Planning screen with local draft persistence, ICAO FPL text drafting, saved-plan listing and text export/share.
- Aircraft profile and performance worksheet remain stored locally on the device using Android SharedPreferences.
- AFM chart references for PT6A-66B remain bundled in the Performance screen.

## Limitations
- Numeric interpolation of AFM performance charts and OEI performance calculation are NOT implemented in this build. The chart images remain available for consultation. This build must not be represented as an automatic performance calculator.
- Flight plan generation is a drafting aid only. It does not validate route, equipment codes, fuel, alternate, NOTAM, AIP or IFPS acceptance, and it does not file to EUROCONTROL.
- NM B2B flight-plan filing is subject to eligibility and access conditions.
- Aircraft profile, worksheet and draft-plan data remain on this device and are not synchronised to GitHub or another device.


## Version 2.0.4 – AFM interpolation engine (initial chart datasets)

- Added a reusable curve interpolation engine with piecewise-linear interpolation, interpolation between condition curves, inverse lookup, and strict no-extrapolation behavior.
- Added digitized PT6A-66B Supplement 15 Rev. 4 datasets for Figure 5/1 (maximum takeoff weight, Flaps MID / landing gear DOWN) and Figure 25 (OEI service ceiling, flaps retracted).
- The Performance screen now calculates these two outputs from weight / pressure altitude / SAT inputs and shows source figure and PDF page.
- Added original AFM chart references for the OEI figure series.
- See `app/src/main/assets/AFM_DIGITIZATION_README.txt` for chart scope and data quality notes.


## Version 2.0.4 — AFM icing information
- Adds an icing-condition selector to Performance.
- Applies the AFM Supplement 15 +22°C SAT correction before evaluating Figure 5/1 when icing is selected.
- Adds AFM-sourced icing limitations, operating sequence, climb/landing performance notes and severe-icing cautions, with source page references.
- The displayed icing notes are kept separate from numerical performance outputs where a complete digitized curve dataset is not available.


## Version 2.0.5
- Performance inputs changed to AFM-domain dropdowns: PA 1,000 ft, SAT 2°C, weight 250 lb where supported.
- Separate SAT selectors for Supplement 15 Figure 5/1 and Figure 25; SAT 20–40°C is clearly identified as the Figure 5/1 chart domain only.
- Performance selections and calculation results persist across screen rotation; selected tab is restored.
- Fixed Crosswind Toast context and Flight Plan export field naming/type handling.


## Version 2.0.6 UI and Tutor updates
- Cockpit altitude selector: ft / m; ground speed selector: kt / km/h / mph; vertical speed follows altitude units (ft/min or m/min).
- Removed cockpit manual track controls, refresh button, and recent-points button; GPS updates automatically while Cockpit is open.
- Added dL and cL to volume conversion.
- Tutor foreground notification is ongoing and includes a chronometer, elapsed time, distance, a "RIAVVIA CONTATORE" action, and a STOP action.
- Removed Aircraft, Performance, and Flight Plan from the visible navigation.

## Version 2.0.7 — Cockpit selector fix
- Fixed spinner state handling: initial Android Spinner selection events no longer overwrite the selected unit.
- Unit selectors now update the displayed readings and unit labels in place, without rebuilding the Cockpit screen.
- The selected altitude and speed units persist across tab changes and app restarts using SharedPreferences.
- Repeated changes in both directions are supported (ft ↔ m; kt ↔ km/h ↔ mph).
- Dashboard refresh also updates unit labels and converted values.


## AeroPhone Cockpit 2.1.0
- Renamed the installed application label, main header, timer/alarm labels and Tutor notification to AeroPhone Cockpit.
- Version code 30; version name 2.1.0.

## Previous PhoneCockpit 2.0.8
- Renamed the installed application label and in-app header to PhoneCockpit.
- Replaced Cockpit Spinner widgets with explicit unit-selection dialogs so the choices open reliably on tap.
- Altitude choices: ft and m; speed choices: kt, km/h and mph. Selections persist and refresh values immediately.
- Tutor foreground notification now displays average speed (km/h), elapsed time and GPS distance.


## Tutor GPS – ripresa dopo perdita del segnale

Il Tutor conserva l'ultimo fix GPS valido. Quando il segnale torna, collega l'ultimo fix alla prima nuova posizione se l'intervallo è entro 5 minuti e la velocità implicita è plausibile; ignora fix duplicati o fuori ordine. Per interruzioni più lunghe, riparte dal nuovo fix senza aggiungere una distanza stimata non attendibile. La media è ricalcolata sulla distanza valida e sul tempo complessivo del contatore.

## Airport Database (v2.2.0)

A new AIRPORTS tab provides worldwide airport and runway lookup, including small airfields and heliports represented in the OurAirports dataset. On first use, select **SCARICA / AGGIORNA DATABASE** while connected to the internet. Records are imported into a local SQLite database and can then be searched offline. Refresh is manual.

The dataset includes airport identifiers (ICAO where assigned), IATA codes where assigned, location, coordinates, field elevation, runway designators, dimensions, surface, lighting/closed status, and true runway headings where available. OurAirports does not supply magnetic runway headings in these files; the app marks them unavailable rather than deriving or inventing them.

Source and terms: https://ourairports.com/data/ (public domain; no guarantee of accuracy or fitness for use). This database is for reference only, not for navigation or operational decisions. Always use current official AIP, charts and NOTAM.


## Versione 2.3.0 – Navigazione

- La schermata iniziale presenta tutte le sezioni in una griglia di riquadri con icone, senza barra di schede orizzontale.
- Ogni sezione include il comando **⌂ HOME** sotto il titolo per tornare direttamente al menu iniziale.
- La schermata iniziale viene ripristinata anche al primo avvio; la sezione aperta viene mantenuta durante la rotazione/ricreazione dell'attività.


## Versione corrente

- Version code: 32.
- Version name: 2.3.0.


## Google AdMob (2.9.2)

- Google Mobile Ads SDK Android: `play-services-ads:23.6.0`.
- Google UMP consent SDK: `user-messaging-platform:3.2.0`.
- AdMob App ID: `ca-app-pub-4373939767836308~3730804824`.
- Adaptive anchored banner unit: `ca-app-pub-4373939767836308/7109289971`.
- Banner rendered in a dedicated bottom layout slot; the app content is measured above it and is not overlaid.
- UMP consent information is refreshed at each app launch; ads are requested only when `canRequestAds()` allows it.
- A privacy-options entry point is shown when UMP reports that it is required.
- The banner follows Activity pause/resume/destroy lifecycle callbacks.

Create and publish the relevant privacy messages in AdMob > Privacy & messaging. Ad serving may take up to an hour after creating a new ad unit. Google recommends test ad units during development; replace the production unit with the Android test banner ID while testing if needed.


### Comando rapido annunci — 2.9.1
Nella schermata HOME, quattro tocchi rapidi sul logo AeroPhone Cockpit entro 1,8 secondi nascondono il banner AdMob e salvano la preferenza sul dispositivo. Ripetendo la sequenza, gli annunci vengono riattivati.


## Versione 2.9.2 – AdMob e comando rapido annunci

- Prima apertura della 2.9.2: reset una tantum del vecchio flag di test, così gli annunci partono attivi dopo l'aggiornamento.
- Quattro tocchi rapidi sul logo nella schermata HOME (entro 2,5 secondi) alternano annunci attivi/disattivi. La scelta viene salvata sul dispositivo e resta valida dopo la chiusura e il riavvio.
- Conferma a schermo tramite messaggio; la disattivazione rimuove il banner e la riattivazione richiede nuovamente il caricamento.
- Stato di caricamento e messaggi di errore AdMob/UMP visibili nell'area banner: consenso non disponibile, errore di richiesta o assenza di annunci (no fill) non lasciano più uno spazio apparentemente vuoto.
- Il pulsante Opzioni privacy resta separato dal comando rapido e viene mostrato quando richiesto da UMP.
- Version code 49; version name 2.9.2. La chiave di firma permanente e il workflow APK + AAB restano invariati.

Nota: la presenza del codice AdMob non garantisce che Google restituisca sempre un annuncio. Account, pubblicazione dell'unità, consenso, rete e disponibilità degli annunci possono produrre un no-fill; in tal caso la schermata mostra il relativo errore. Non cliccare mai sugli annunci reali per testarli.
