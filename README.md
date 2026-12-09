# Meteo Neige SMS

Application Android qui reçoit le **bulletin d'estimation du risque d'avalanche (BERA)** et la **météo de montagne** par **SMS**, sans réseau de données côté montagne.

L'application a deux modes, que l'on choisit dans le menu ⋮ en haut à droite :

| Mode | Rôle |
|---|---|
| **Client** (randonneur) | Choisit un massif ou un point sur une carte de France hors ligne, envoie une requête SMS au serveur, puis décode et affiche la réponse : rosace, risque, enneigement, météo… |
| **Serveur** (téléphone fixe connecté) | Écoute les SMS reçus, télécharge le BRA (Météo-France) ou la prévision (Open-Meteo), puis répond par SMS avec le texte du bulletin compressé par dictionnaire. |

> Avertissement : le texte transmis peut être **abrégé** faute de place. Il ne remplace ni le bulletin officiel complet, ni l'observation sur le terrain, ni la formation à la sécurité en montagne.

---

## Compilation

- **Android Studio récent** (version 2026.x), car le projet utilise AGP 9.5.3, Gradle 9.9.3, Kotlin intégré à AGP et `compileSdk 37.1`, une version exigée par Compose 1.13. Si Studio le demande, installez le SDK Platform **Android 37.1** depuis le SDK Manager.
- `minSdk 26` (Android 8.0) et `targetSdk 36`.
- Ouvrez le dossier `MeteoNeigeSMS/` dans Studio, ou lancez la commande suivante :

```bash
./gradlew assembleRelease        # APK dans app/build/outputs/apk/release/
./gradlew testDebugUnitTest      # tests : 179 BRA réels encodés puis décodés, météo, protocole
./gradlew testDebugUnitTest -Pscreens=true --tests 'fr.meteoneigesms.ui.*'   # captures d'écran PNG dans app/build/screens/
```

- Le projet produit un APK par architecture (`arm64-v8a`, `armeabi-v7a`, `x86_64`) et un APK `universal`. Installez **`app-arm64-v8a-release.apk`**, qui pèse environ 96 Mo, sur tout téléphone récent. Ce poids vient surtout de la carte hors ligne : 59 Mo pour la France jusqu'au zoom 9 et 26 Mo pour les massifs aux zooms 10 et 11.
- La version release est signée avec la clé de débogage pour simplifier les essais. Pour une publication, remplacez `signingConfig` par votre propre keystore.

## Utilisation

### Client

1. Ouvrez **Paramètres** et saisissez le numéro du téléphone serveur. Choisissez aussi le nombre de SMS pour le BERA : de 1 à 4. Si le serveur exige un code d'accès, saisissez-le : il est ajouté à la fin de chaque demande.
2. Choisissez l'onglet **BERA** ou **Météo** dans la barre du bas.
3. Indiquez une position : bouton de géolocalisation, ou appui sur la carte. En mode BERA, la carte affiche les contours des massifs et le massif touché est sélectionné. En mode Météo, un curseur règle l'altitude de la prévision de 0 à 5 000 m (0 = relief du point).

Les trois étapes **1 Position**, **2 Réponse** et **3 Bulletin** sont rappelées en bas de l'écran ; un appui sur une pastille y mène directement.
4. Écran **Envoi** : l'appli affiche le SMS à envoyer et propose trois actions : **Copier**, **Appli SMS** (le message est prérempli) ou **Envoyer**, qui envoie directement si l'autorisation SMS a été accordée. Un sablier reste affiché jusqu'à la confirmation d'envoi.
5. Écran **Réponse** (flèche en bas) : un sablier reste affiché jusqu'à la réception. Si l'appli n'a pas l'autorisation de lire les SMS, collez la réponse à la main dans la zone prévue.
6. Écran **Bulletin** : affichage complet. Le dernier résultat reste consultable hors ligne.

### Serveur

Il faut un téléphone dédié, branché sur secteur, avec un forfait SMS illimité et une connexion par données mobiles ou Wi-Fi.

1. Dans le menu ⋮, choisissez **Mode serveur**.
2. Onglet **Écoute** : activez l'interrupteur, puis accordez les autorisations SMS et notifications et supprimez la restriction de batterie. Un service de premier plan maintient l'écoute et redémarre avec le téléphone.
3. Onglet **Configuration** : saisissez la clé Météo-France et choisissez le format (NB2 par défaut, NB1 en option), le nombre maximal de SMS (1 à 4), la liste blanche, le code d'accès et le quota par numéro.
4. La zone **Traiter une requête manuellement** permet de tester une demande sans SMS. Collez par exemple `NVB 69 3` : la réponse s'affiche avec sa longueur et le nombre de SMS. Vous pouvez la copier ou l'envoyer à un numéro.
5. L'onglet **Journal** liste tous les SMS reçus et envoyés, avec le numéro, l'heure et le statut.

Le serveur accepte **tous les numéros** par défaut. La liste blanche est facultative.

**Code d'accès (facultatif)** : le serveur peut n'accepter que les SMS contenant un mot convenu, par exemple `NVB 69 3 myrtille`. Le bouton **Générer** tire un mot de 6 à 10 lettres du dictionnaire. Le code est comparé sans tenir compte de la casse ni des accents. Un SMS sans code est ignoré sans réponse et noté « refusé (code absent) » dans le journal. Code et liste blanche se cumulent.

## Clé API Météo-France (gratuite)

1. Créez un compte sur <https://portail-api.meteofrance.fr/>.
2. Souscrivez à l'API **« Bulletin Avalanche » (DPBRA)**.
3. Générez une clé de type **« API Key »**, avec une durée de validité longue. N'utilisez pas le type OAuth2, dont le jeton expire au bout d'une heure.
4. Collez la clé dans **Configuration**, puis appuyez sur **Tester** : le test récupère le bulletin du Couserans, massif 69.

L'API est gratuite et limitée à 100 requêtes par minute. Sans clé, le serveur se rabat sur l'archive publique `files.data.gouv.fr/meteofrance/data/BULLETIN/BRA/`, qui fonctionne sans compte mais est publiée avec 1 à 2 jours de retard. Le bulletin affiché indique alors qu'il concerne une date passée.

Le serveur garde les bulletins en cache mémoire (20 minutes) et sur disque. En mode serveur, une option activée par défaut télécharge automatiquement les 36 BERA chaque soir à 17 h (avec jusqu'à 3 reprises toutes les heures si un bulletin manque ou date d'avant aujourd'hui) afin de pouvoir répondre même en cas d'indisponibilité de l'API. Un bouton permet aussi de lancer un téléchargement manuel de tous les BERA.

## Météo

Les prévisions viennent d'[Open-Meteo](https://open-meteo.com/en/docs/meteofrance-api) : modèles Météo-France AROME et ARPEGE, avec correction d'altitude. Le service ne demande pas de clé. Il est gratuit pour un usage non commercial et au-dessous de 10 000 appels par jour. L'attribution **CC BY 4.0** est obligatoire et l'appli l'affiche.

Le SMS météo tient en **un seul SMS** de 160 caractères. Il contient 16 pas de 3 heures, soit 48 heures, puis 4 jours supplémentaires. Pour chaque pas, il donne :

- la température et le temps (code WMO) ;
- la pluie et la neige ;
- la direction du vent, sa vitesse et les rafales ;
- l'isotherme 0 °C et la nébulosité.

Chaque jour supplémentaire donne les températures minimale et maximale, les cumuls, le vent et les rafales.

## Texte du BERA (format NB2)

Le serveur envoie le texte **complet** du bulletin, compressé par un dictionnaire de 22 137 mots et expressions (`app/src/main/assets/bera_dico.txt`), commun au serveur et à l'application. Aucune IA n'est utilisée.

- Champs transmis, par ordre de priorité : départs spontanés, déclenchements provoqués, titre, stabilité (texte, puis texte sans titre s'il n'est pas déjà contenu dans le texte), pentes, qualité de la neige, météo, risque J+2.
- Si la place manque, le premier champ qui ne tient pas est coupé à la fin d'une phrase, puis l'envoi s'arrête.
- Un caractère absent du dictionnaire est supprimé à l'encodage.
- Le format NB1 (résumé court en clair) reste disponible en option sur le serveur.

## Protocole SMS

### Requêtes (client → serveur)

| SMS | Sens |
|---|---|
| `NVB 69 3` | BERA du massif 69, réponse en 3 SMS au maximum (1 à 4). |
| `NVB 42.8421,1.1532 2` | BERA du massif qui contient le point, ou à défaut du massif le plus proche à moins de 15 km. |
| `NVM 45.9237,6.8694 @2500` | Météo au point, à 2 500 m. Sans `@`, l'altitude est celle du relief. |
| `BERA Couserans` / `BRA Mont-Blanc` / `AVALANCHE 69` | Requête en clair, depuis n'importe quel téléphone. La réponse est lisible sans l'appli. |
| `METEO 45.92,6.87 2200m` | Météo en clair, en 1 SMS. |
| `AIDE` | Mode d'emploi. |

Les coordonnées doivent comporter des décimales. Les noms de massifs sont reconnus même mal orthographiés.

### Réponses (serveur → client)

- `NB2<données><espace><texte codé>` : BERA, format par défaut. Le texte codé n'utilise que `A-Za-z0-9+/` ; chaque mot du dictionnaire est codé sur 1, 2 ou 3 caractères. NB2 correspond à la version 1 du dictionnaire : un nouveau dictionnaire impose un nouveau préfixe (NB3).
- `NB1<données><espace><texte résumé>` : BERA, ancien format. Les **données**, identiques à celles de NB2, tiennent en **85 caractères au maximum**, en base 64 avec CRC-12. Le reste du SMS est occupé par un résumé en clair.
- `NM1<données>` : météo, 157 caractères de données.
- `NE1 <code> <message>` : erreur. Les codes sont les suivants :
  - 1 : pas de bulletin, hors saison ;
  - 2 : massif inconnu ;
  - 3 : point hors zone ;
  - 4 : erreur réseau ;
  - 5 : format invalide ;
  - 6 : refus (liste blanche ou quota) ;
  - 9 : erreur interne.

Tous les textes sont limités à l'alphabet **GSM 7 bits**. Un SMS compte 160 caractères ; dans un message de plusieurs SMS, chaque partie en compte 153. Un seul caractère hors alphabet ferait basculer le message en UCS-2, limité à 70 caractères par SMS. Un SMS de 3 parties offre donc 459 caractères, et un SMS de 4 parties 612 caractères.

### Contenu binaire du BERA (≈ 500 bits)

Le bloc de données contient, dans l'ordre :

- massif ; date de validité ; date et heure du bulletin ; indicateur d'amendement ;
- risque bas et risque haut, chacun avec son évolution diurne ; type de limite (altitude, est/ouest ou sud/nord) et altitude limite ;
- risque maximal et risque maximal à J+2 ;
- **rosace sur 8 bits**, un bit par orientation : la rosace tient en 8 bits, soit 1,3 caractère ;
- deux situations avalancheuses typiques : neige fraîche, neige ventée, couche fragile persistante, neige humide, avalanches de fond ;
- présence d'un avis ;
- limites d'enneigement nord et sud ; enneigement nord et sud à 1, 2 ou 3 altitudes ;
- neige fraîche sur 1 à 7 jours (minimum, maximum, pluie), avec son altitude ;
- météo, jusqu'à 7 échéances : vent à deux altitudes, isotherme 0 °C, limite pluie-neige, temps sensible, mer de nuages ;
- risque maximal des 7 jours précédents.

## Autorisations et Android 13 ou plus récent

- **SMS** : les autorisations `SEND_SMS` et `RECEIVE_SMS` sont nécessaires au serveur et facultatives pour le client (sans elles, on copie-colle). Pour une application installée hors du Play Store (APK), Android 13 et les versions suivantes grisent ces autorisations, qui deviennent des **« paramètres restreints »**. Pour les débloquer, ouvrez **Paramètres > Applications > Meteo Neige SMS > ⋮ > Autoriser les paramètres restreints**, puis accordez l'autorisation SMS.
- **Batterie** : exemptez le serveur de l'optimisation de batterie, avec le bouton **Régler**. Sur certaines surcouches (Xiaomi, Huawei, Samsung), autorisez aussi le démarrage automatique.
- **Google Play** : Google n'autorise les autorisations SMS qu'aux applications SMS par défaut ou à des cas d'usage précis. Pour une diffusion publique, privilégiez **F-Droid** ou des APK publiés sur GitHub. Le client reste utilisable sans autorisation SMS, par copier-coller ou avec l'appli SMS du téléphone.

## Architecture

```
app/src/main/java/fr/meteoneigesms/
├── proto/    Protocole : BitIO (bits, base 64, CRC-12), Gsm7, BeraCodec, MeteoCodec, TextDico (NB2), AccessCode,
│             Protocol, PlainText, Massifs, Labels
├── data/     BraFetcher (API DPBRA puis archive), BraXmlParser, OpenMeteoClient, MassifGeo (point → massif), Http
├── server/   ServerEngine (requête → réponse), Summary (résumé NB1), ServerRunner (liste blanche, code, quota, wakelock),
│             ListeningService (premier plan), SmsReceiver, SmsSender, BootReceiver
├── store/    Settings, SmsLog (journal JSONL, 2 000 entrées), ResultStore (derniers résultats)
└── ui/       Compose Material 3 : NeigeApp, ClientScreen, BeraView, MeteoView, MapPicker (MapLibre hors ligne),
              ServerScreens (écoute, configuration, journal), réglages, à propos
app/src/main/assets/
├── map/      france_base.pmtiles, france_montagne.pmtiles, style.json, fonts/, sprites/
├── bera_dico.txt     dictionnaire NB2 (version 1)
├── massifs.geojson   contours des 36 massifs
└── exemple_bera.xml
```

## Numéros des massifs

| Alpes | | Pyrénées | | Corse | |
|---|---|---|---|---|---|
| 1 Chablais | 13 Thabor | 64 Pays Basque | 70 Haute-Ariège | 40 Cinto-Rotondo | |
| 2 Aravis | 14 Vercors | 65 Aspe-Ossau | 71 Andorre | 41 Renoso-Incudine | |
| 3 Mont-Blanc | 15 Oisans | 66 Haute-Bigorre | 72 Orlu St-Barthélemy | | |
| 4 Bauges | 16 Pelvoux | 67 Aure-Louron | 73 Capcir-Puymorens | | |
| 5 Beaufortain | 17 Queyras | 68 Luchonnais | 74 Cerdagne-Canigou | | |
| 6 Haute-Tarentaise | 18 Dévoluy | 69 Couserans | | | |
| 7 Chartreuse | 19 Champsaur | | | | |
| 8 Belledonne | 20 Embrunais-Parpaillon | | | | |
| 9 Maurienne | 21 Ubaye | | | | |
| 10 Vanoise | 22 Haut-Var Haut-Verdon | | | | |
| 11 Haute-Maurienne | 23 Mercantour | | | | |
| 12 Grandes-Rousses | | | | | |

## Licences des données

- Bulletins avalanche : © Météo-France, sous Licence Ouverte Etalab.
- Prévisions : Open-Meteo.com, sous licence CC BY 4.0.
- Carte : © contributeurs OpenStreetMap (ODbL), tuiles extraites de Protomaps.
- Contours des massifs : projet vigie-api, d'après Météo-France (Licence Ouverte 2.0).
- MapLibre Native : licence BSD 2-Clause.
- Polices Noto Sans : licence SIL OFL 1.1.

### Mettre à jour la carte

Les fichiers de carte s'extraient avec l'outil `pmtiles` de Protomaps :

```bash
# France métropolitaine, zooms 0 à 9
pmtiles extract https://build.protomaps.com/AAAAMMJJ.pmtiles france_base.pmtiles --region=tools/fr_region.geojson --maxzoom=9
# Zones de montagne, zooms 10 et 11 (le style bascule de l'un à l'autre)
pmtiles extract https://build.protomaps.com/AAAAMMJJ.pmtiles france_montagne.pmtiles --region=tools/mtn_region.geojson --minzoom=10 --maxzoom=11
```

Copiez ensuite les deux fichiers dans `app/src/main/assets/map/`.
