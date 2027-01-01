# HorizonTag

<img src="store/icon-512.png" width="96" align="right" alt="">

**Σήκωσε το κινητό και δες πώς λένε τα βουνά, τα νησιά και τα χωριά γύρω σου**, με την απόσταση και το υψόμετρό τους.
*Hold up your phone and see the names of the mountains, islands and villages around you, with distance and height.*

[**Λήψη / Download: HorizonTag.apk**](https://github.com/polemarxos/Android-HorizonTag/releases/latest/download/HorizonTag.apk) · Android 10+

<p><img src="store/screenshots/el/1.png" width="30%"> <img src="store/screenshots/el/2.png" width="30%"> <img src="store/screenshots/el/3.png" width="30%"></p>

## Ελληνικά

- Τα ονόματα γράφονται πάνω στην κάμερα ή σε σχεδιασμένο τοπίο.
- Κάθε βουνό και νησί έχει δικό του χρώμα, ίδιο στο περίγραμμα και στο όνομά του.
- Γράφει το όνομα του βουνού· με το κουμπί **Κορυφές** και κάθε κορυφή του.
- Δείχνει μόνο όσα φαίνονται στ' αλήθεια: υπολογίζει το ανάγλυφο και την καμπυλότητα της Γης.
- Η Ελλάδα και η Κύπρος είναι μέσα και δουλεύουν χωρίς ίντερνετ. Άλλες χώρες της Ευρώπης κατεβαίνουν μία φορά: **Ρυθμίσεις → Άλλες χώρες**.
- Κράτα το δάχτυλο σε ένα σημείο του χάρτη για να δεις τη θέα από εκεί.
- Αναζήτηση, φωτογραφία με τα ονόματα πάνω, ζουμ, πλάγια οθόνη.

**Τα ονόματα πέφτουν λίγο δίπλα;** Οι πυξίδες των κινητών έχουν σφάλμα. Κούνησε το κινητό σχηματίζοντας ένα 8, ή πάτα **Ευθυγράμμιση** και σύρε ώσπου η κίτρινη γραμμή να πέσει πάνω στα βουνά.

## English

- Names over the camera or over a drawn landscape.
- Every mountain and island has its own colour, the same on its outline and its name.
- Shows the name of the mountain; the button **Summits** adds each of its summits.
- Shows only what is really in sight: it works with the terrain and the curve of the Earth.
- Greece and Cyprus are inside and work without internet. Other countries of Europe are downloaded once: **Settings → Other countries**.
- Hold your finger on a spot of the map to see the view from there.
- Search, photos with the names on them, zoom, works sideways too.

**Names a little off?** Phone compasses have an error. Hold the phone still for a moment: the app looks for the mountains in the camera picture and corrects it by itself. If they are not clear, press **Align** and drag until the yellow line sits on the mountains.

Camera and location never leave the phone. The internet is used for map pictures, countries you download and new versions of the app. Not for navigation or mountain safety.

## Build

`./gradlew testDebugUnitTest assembleRelease`. The screens: add `-Pscreenshots`. A release is signed with `keystore/release.jks` (not in the repository).

Map data: `mapdata/fetch.py`, `mapdata/data.py tiles | mapdata/getdem.py`, `mapdata/data.py base app/src/main/assets/base`, `mapdata/data.py packs out`. The countries are in the branch `packs`; `packs.json` is also in the app's assets.

## Data

Names and heights © [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors, through [Overture Maps](https://overturemaps.org) (ODbL). Terrain: Copernicus DEM GLO-90, © DLR e.V. 2010–2014 and © Airbus Defence and Space GmbH 2014–2018, provided under COPERNICUS by the European Union and ESA; all rights reserved.
