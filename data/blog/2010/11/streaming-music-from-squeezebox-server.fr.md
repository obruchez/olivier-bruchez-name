<!-- translation="auto" of="15bb40a0f887" -->
[Il y a quelques années](/blog/2007/12/apple-iphone-ipod-touch-as-slimserver), j’ai remarqué qu’il n’était pas possible de diffuser de la musique en streaming depuis Squeezebox Server (auparavant appelé SlimServer, puis SqueezeCenter) vers un iPod Touch. Heureusement, les choses ont changé : des [bugs](http://bugs.slimdevices.com/show_bug.cgi?id=6266) ont été corrigés et iOS 4 prend maintenant en charge le [multitâche](http://en.wikipedia.org/wiki/IOS_%28Apple%29#Multitasking) (depuis juin 2010). Il y a quelques semaines, j’ai réinstallé Squeezebox Server sur mon serveur Ubuntu et j’ai réalisé qu’il était enfin possible d’utiliser mon iPhone pour écouter la musique de mon serveur. Voici comment je fais actuellement :

1. Lancez Safari sur votre iPhone
2. Entrez l’URL suivante : http://myserver:9000/stream.mp3 (ou http://user:password@myserver:9000/stream.mp3, mais c’est moins sûr et Safari affichera un message d’avertissement)
3. Lancez [iPeng](http://penguinlovesmusic.de/) (une application de télécommande pour Squeezebox Server) ou n’importe quelle autre application équivalente
4. Ajoutez des morceaux au lecteur correspondant à votre iPhone et lancez la lecture

Je ne sais pas si c’est la meilleure façon de faire ou non, donc toute indication ou suggestion sera appréciée. D’après mon expérience, le principal inconvénient de cette méthode est que Safari met beaucoup d’audio en mémoire tampon avant de le lire, donc attendez-vous à un long délai (15-30 secondes) au lancement d’un nouveau morceau. De plus, vous ne pourrez pas utiliser Safari pour accéder à d’autres sites. Je suppose qu’un client de streaming dédié (à la place de Safari Mobile) pourrait aider, mais je ne sais même pas si une telle application existe.

**Mise à jour (27 novembre 2010)**. Il existe un client de streaming appelé [OPlayer Lite](http://itunes.apple.com/us/app/oplayer-lite/id385907472) qui, d'après mon expérience, met en mémoire tampon environ deux fois moins d'audio que Safari Mobile. Je viens aussi de découvrir une autre application appelée [Squeezecast](https://web.archive.org/web/20110204103419/http://itunes.apple.com:80/us/app/squeezecast/id344982128?), mais elle n'est pas gratuite (elle coûte 5,99 $, ce qui semble cher puisqu'elle a apparemment toujours besoin d'iPeng pour gérer les listes de lecture). Est-ce que quelqu'un l'a déjà utilisée ?

Une autre "astuce" que j'utilise maintenant consiste à me connecter depuis mon iPhone avec l'URL suivante :

*http://user:password@myserver:9000/stream.mp3?name=Olivier%27s+iPhone&bitrate=160*

Le paramètre "bitrate" de l'URL force le débit à la valeur indiquée si le lecteur n'existe pas encore (vous n'avez donc pas à le changer dans les réglages). Le paramètre "name" est le nom du lecteur à utiliser ou à créer. De cette façon, votre iPhone ne créera pas un nouveau lecteur chaque fois que votre adresse IP change. Malheureusement, cette fonctionnalité n'est toujours pas prise en charge dans Squeezebox Server. Il y a une [demande de fonctionnalité à ce sujet sur bugs.slimdevices.com](http://bugs.slimdevices.com/show_bug.cgi?id=801) qui est ouverte depuis 2005 ! La bonne nouvelle, c'est qu'il est assez simple de patcher Squeezebox Server. Dans la fonction processURL de Slim/Web/HTTP.pm, ajoutez les lignes suivantes :

```
if ($params->{'name'}) {
  $address = $params->{'name'};
  main::INFOLOG && $log->is_info && $log->info("processURL using address=$address");
}
```

juste avant :

```
$client = Slim::Player::Client::getClient($address);
```

et les lignes suivantes :

```
if ($params->{'name'}) {
  $client->name($params->{'name'});
}
```

juste après :

```
if ( $params->{userAgent} ) {
  ...
  $client->name( $agent . ' ' . string('FROM') . ' ' . $address );
}
```

**Mise à jour (9 février 2011)**. [iPeng prend maintenant en charge la lecture](http://penguinlovesmusic.de/2011/02/08/playback-comes-to-ipeng/) (c'est-à-dire qu'il peut servir de lecteur Squeezbox sans aucune application tierce). La fonctionnalité n'est pas gratuite (elle est disponible sous forme d'achat intégré), mais, d'après mes tests, elle vaut largement son prix (4,99 $).
