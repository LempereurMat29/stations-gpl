# Stations GPL

Appli Android (Kotlin, Jetpack Compose) qui liste les stations de carburant (GPL par défaut, gazole, essences)
le long d'un itinéraire routier, avec prix, horaires, autonomie et navigation.

Données : flux officiel « Prix des carburants en France » (data.economie.gouv.fr), itinéraires Valhalla / OSRM,
adresses IGN Géoplateforme, cartes IGN et OpenStreetMap, noms des stations OpenStreetMap.

## Installer
Télécharger `StationsGPL.apk` depuis la dernière [release](../../releases/latest). L'appli signale elle-même
les nouvelles versions au démarrage.

## Publier une version
Chaque push sur `main` lance le build GitHub Actions : tests, APK signé, puis release `v1.0.N`
(N = numéro de build). La clé de signature est chiffrée (`app/signing.keystore.enc`) ; le build la déchiffre
avec le secret `SIGNING_PASSWORD`.

## Mettre à jour l'appli
Au démarrage, l'appli interroge `releases/latest` de ce dépôt. Si le numéro de build est plus récent que le sien,
un bandeau « Version N disponible » propose de télécharger le nouvel APK, à installer par-dessus l'ancien.
