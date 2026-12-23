# Calendario con legenda

Widget Android per la schermata Home: agenda dei prossimi giorni con una **legenda** dei calendari in alto.
Tocca un calendario nella legenda per spegnerlo o riaccenderlo: l'elenco si aggiorna subito.

- Legge i calendari già presenti sul telefono (Google, Outlook sincronizzato, festività…).
- 🗑️ Raccolta differenziata (Geovest, Massa Finalese): se attivata, scarica una volta al giorno le date da
  `calcio-cinema` (docs/raccolta/date.json) e le scrive in calendari locali, uno per tipo con il suo colore,
  con l'evento la sera prima alle 18:10 e un avviso 10 minuti prima. È l'unica funzione che usa Internet.
- Tocca un evento per aprirlo nell'app Calendario; tocca la data in alto per aprire il calendario di oggi.
- ⚙ apre le impostazioni: quali calendari mettere nella legenda (max 6), nomi corti, giorni da mostrare (7/14/30/60).
- Si aggiorna da solo quando cambia un evento e dopo mezzanotte.

## Installazione

Ogni modifica su `main` compila l'APK con GitHub Actions e lo pubblica nella release **ultima**:
`https://github.com/maurodellovo/calendario-widget/releases/tag/ultima`

Dal telefono: scarica `CalendarioLegenda.apk`, aprilo e consenti l'installazione da questa fonte.
Le nuove versioni si installano sopra la precedente (stessa chiave di firma `app/debug.keystore`).
