<!-- translation="auto" of="03c77679638c" -->
[Flickr](http://www.flickr.com/photos/bruchez/) (le célèbre site Web de partage de photos) a introduit le [géotagging](http://en.wikipedia.org/wiki/GeoTagging) le 28 août 2006, mais je ne me suis intéressé à cette fonctionnalité qu'il y a quelques semaines, principalement parce que je ne possède pas (encore) de GPS. Cependant, utiliser un GPS et un outil comme [RoboGEO](http://www.robogeo.com/) n'est pas la seule façon de géotagger ses photos. Avec Flickr, on peut simplement glisser-déposer une photo sur une carte et la positionner plus ou moins précisément. Le problème, pour moi du moins, est que Flickr utilise Yahoo! Maps (assez logique, puisque Yahoo! a racheté Flickr en 2005), qui est de loin de ne pas être le meilleur service de cartographie pour la Suisse (allez voir [ma carte Flickr](http://www.flickr.com/map/?&user_id=73293249@N00&fLat=46.245938&fLon=6.951598&zl=8) et vous comprendrez pourquoi). Heureusement, quelqu'un a créé [un bookmarklet très pratique](https://web.archive.org/web/20060629012952/http://typolis.net:80/sumaato/stories/4323/) qui permet de géotagger ses photos sur Flickr en utilisant [Google Maps](http://maps.google.com/), qui est déjà meilleur pour la Suisse que Yahoo! Maps. Encore mieux : [map.search.ch](http://map.search.ch/), certainement le service de cartographie le plus détaillé pour la Suisse.

Pour autant que je sache et contrairement à [Google Maps](https://developers.google.com/maps/) et [Yahoo! Maps](http://developer.yahoo.com/maps/), map.search.ch n'offre pas d'API pour développer des applications tierces. Alors comment géotagger ses photos avec ce service, exactement ? La première étape est d'utiliser l'URL suivante :

<http://map.search.ch/600000,200000>

Cela forcera map.search.ch à utiliser les [coordonnées suisses](http://en.wikipedia.org/wiki/Swiss_coordinates) (du moins pour son point de référence, situé à Berne). Par défaut, vous serez en "mode interactif", donc utilisez simplement la souris pour naviguer à travers la Suisse et pour zoomer et dézoomer. Quand vous avez trouvé la position que vous cherchiez, passez simplement en "mode statique". Vous obtiendrez une URL comme celle-ci :

<http://map.search.ch/600000,200000?x=-123746&y=102334&z=1024>

Les coordonnées suisses du point au centre de l'image sont données par :

```
Y = 600000 + (x * 1024 / z) / 1.25
X = 200000 - (y * 1024 / z) / 1.25
```

Vous pouvez convertir les coordonnées suisses ci-dessus en [coordonnées WGS84](http://en.wikipedia.org/wiki/WGS84) en utilisant, par exemple, [les formules données par swisstopo](https://web.archive.org/web/20080328183728/http://www.swisstopo.admin.ch/internet/swisstopo/en/home/topics/survey/sys/refsys/projections.html) :

```
Y' = (Y - 600000) / 1000000
X' = (X - 200000) / 1000000

L' = 2.6779094
   + 4.728982 * Y'
   + 0.791484 * Y' * X'
   + 0.1306 * Y' * X'^2
   - 0.0436 * Y'^3

P' = 16.9023892
   + 3.238272 * X'
   - 0.270978 * Y'^2
   - 0.002528 * X'^2
   - 0.0447 * Y'^2 * X'
   - 0.0140 * X'^3

L = L' * 100 / 36
P = P' * 100 / 36
```

Ensuite, ajoutez simplement les tags suivants à votre photo :

`geotagged`\
`geo:lon=xx.xxxxxx` (valeur de `L`)\
`geo:lat=xx.xxxxxx` (valeur de `P`)

Enfin, utilisez par exemple le [Flickr Map GeoCoding Bookmarklet](https://web.archive.org/web/20060629012952/http://typolis.net:80/sumaato/stories/4323/) que j'ai mentionné plus haut pour géotagger votre photo à partir des coordonnées données dans les tags. Et voilà, votre photo est géotaggée !

Pour faciliter tout le processus, j'utilise actuellement un petit utilitaire qui surveille le presse-papiers et convertit automatiquement les URL de map.search.ch directement en tags Flickr. Bien sûr, ce n'est pas une solution satisfaisante, mais c'est toujours mieux que rien !
