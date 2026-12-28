<!-- translation="auto" of="19491e69a74e" -->
Ce qui suit, ce sont quelques statistiques brutes et quelques graphiques que j'ai générés avec [imdb-stats](https://github.com/obruchez/imdb-stats), un petit projet écrit en Scala, [gnuplot](http://www.gnuplot.info/) et les [fichiers de données d'IMDb](http://www.imdb.com/interfaces/). C'est un travail en cours.

Note : je ne suis pas statisticien (évidemment).

Au 21 décembre 2017, il y a 4,700,498 titres dans les fichiers de données d'IMDb.

## Types de titres

Les titres peuvent être répartis en 10 types différents :

- Épisode TV : 3,120,588 (66.39%)
- Court métrage : 596,395 (12.69%)
- Long métrage : 471,950 (10.04%)
- Vidéo : 189,542 (4.03%)
- Série TV : 139,903 (2.98%)
- Téléfilm : 121,916 (2.59%)
- Mini-série TV : 20,912 (0.44%)
- Jeu vidéo : 20,707 (0.44%)
- Émission spéciale TV : 10,422 (0.22%)
- Court métrage TV : 8,163 (0.17%)

## Années

4,430,900 titres (94.26%) ont une année de début et/ou de fin définie :

- minimum : 1,874.00
- maximum : 2,115.00
- moyenne : 1,999.21
- médiane : 2,008.00
- mode : 2,016.00
- écart type : 22.40

![](/blog/images/2017/12/having-fun-with-imdb-dataset-files-2.png)

Le titre le plus ancien dans IMDb est [The Passage of Venus](http://www.imdb.com/title/tt3155794/) (1874). Et, oui, la sortie de [100 Years](http://www.imdb.com/title/tt5174640/) est prévue pour 2115 !

## Durées

1,445,426 titres (30.75%) ont une durée définie :

- minimum : 1.00
- maximum : 125,156.00
- moyenne : 46.79
- médiane : 30.00
- mode : 30.00
- écart type : 116.51

![](/blog/images/2017/12/having-fun-with-imdb-dataset-files-3.png)

La plupart des durées supérieures à 1,000 minutes sont des vidéos expérimentales, des durées totales de séries, des erreurs, etc.

Voici les statistiques et le graphique des fréquences pour les longs métrages uniquement :

- nombre : 292,149
- minimum : 1.00
- maximum : 14,400.00
- moyenne : 87.51
- médiane : 88.00
- mode : 90.00
- écart type : 53.54

![](/blog/images/2017/12/having-fun-with-imdb-dataset-files-4.png)

Pour les courts métrages uniquement :

- nombre : 388,272
- minimum : 1.00
- maximum : 1,834.00
- moyenne : 13.27
- médiane : 11.00
- mode : 10.00
- écart type : 10.04

![](/blog/images/2017/12/having-fun-with-imdb-dataset-files-5.png)

Il y a un certain recoupement entre les courts métrages et les longs métrages. Je ne suis pas sûr que ce soit tout à fait logique (p. ex. un long métrage de moins de 10 minutes ou un court métrage de plus de 100 minutes ?).

## Notes

789,386 titres (16.79%) ont une note.

- minimum : 1.00
- maximum : 10.00
- moyenne : 6.94
- médiane : 7.10
- mode : 7.20
- écart type : 1.39

![](/blog/images/2017/12/having-fun-with-imdb-dataset-files-6.png)

## Nombres de votes

Chaque titre qui a une note a au moins 5 votes (c'est une limite imposée par IMDb).

- minimum : 5.00
- maximum : 1,888,855.00
- moyenne : 993.63
- médiane : 20.00
- mode : 5.00
- écart type : 15,252.21

La plupart des titres n'ont pas beaucoup de votes. Le graphique complet des fréquences n'est pas très utile :

![](/blog/images/2017/12/having-fun-with-imdb-dataset-files-7.png)

Si on zoome sur 1,100 votes et moins, on voit un peu mieux ce qui se passe :

![](/blog/images/2017/12/having-fun-with-imdb-dataset-files-8.png)

95% des titres avec des votes sont dans cette zone (c.-à-d. environ 1,100 votes et moins) :

- votes ≥ 10 : 571,597 (72.41%)
- votes ≥ 100 : 174,492 (22.10%)
- votes ≥ 1,000 : 41,927 (5.31%)
- votes ≥ 10,000 : 8,560 (1.08%)
- votes ≥ 100,000 : 1,608 (0.20%)
- votes ≥ 1,000,000 : 23 (0.00%)

Voici la liste des titres avec plus de 1,000,000 votes :

1. 1,888,855 votes : [The Shawshank Redemption](http://www.imdb.com/title/tt0111161/)
2. 1,864,479 votes : [The Dark Knight](http://www.imdb.com/title/tt0468569/)
3. 1,653,332 votes : [Inception](http://www.imdb.com/title/tt1375666/)
4. 1,513,857 votes : [Fight Club](http://www.imdb.com/title/tt0137523/)
5. 1,477,384 votes : [Pulp Fiction](http://www.imdb.com/title/tt0110912/)
6. 1,425,693 votes : [Forrest Gump](http://www.imdb.com/title/tt0109830/)
7. 1,369,869 votes : [The Lord of the Rings: The Fellowship of the Ring](http://www.imdb.com/title/tt0120737/)
8. 1,358,735 votes : [The Matrix](http://www.imdb.com/title/tt0133093/)
9. 1,349,685 votes : [The Lord of the Rings: The Return of the King](http://www.imdb.com/title/tt0167260/)
10. 1,289,627 votes : [The Godfather](http://www.imdb.com/title/tt0068646/)
11. 1,269,450 votes : [The Dark Knight Rises](http://www.imdb.com/title/tt1345836/)
12. 1,269,062 votes : [Game of Thrones](http://www.imdb.com/title/tt0944947/)
13. 1,221,666 votes : [The Lord of the Rings: The Two Towers](http://www.imdb.com/title/tt0167261/)
14. 1,151,888 votes : [Se7en](http://www.imdb.com/title/tt0114369/)
15. 1,120,080 votes : [Interstellar](http://www.imdb.com/title/tt0816692/)
16. 1,095,691 votes : [Gladiator](http://www.imdb.com/title/tt0172495/)
17. 1,089,898 votes : [Batman Begins](http://www.imdb.com/title/tt0372784/)
18. 1,087,575 votes : [Django Unchained](http://www.imdb.com/title/tt1853728/)
19. 1,076,266 votes : [The Avengers](http://www.imdb.com/title/tt0848228/)
20. 1,044,290 votes : [Breaking Bad](http://www.imdb.com/title/tt0903747/)
21. 1,018,092 votes : [Star Wars: Episode IV - A New Hope](http://www.imdb.com/title/tt0076759/)
22. 1,006,010 votes : [The Silence of the Lambs](http://www.imdb.com/title/tt0102926/)
23. 1,004,376 votes : [Inglourious Basterds](http://www.imdb.com/title/tt0361748/)

La plupart de ces titres (mais pas tous) sont des longs métrages. La moyenne et la médiane du nombre de votes pour les longs métrages sont plus élevées que la moyenne et la médiane du nombre de votes pour tous les titres :

- minimum : 5.00
- maximum : 1,888,855.00
- moyenne : 3,108.20
- médiane : 44.00
- mode : 5.00
- écart type : 28,483.48

Mais le graphique ne ressemble toujours pas à une courbe en cloche :

![](/blog/images/2017/12/having-fun-with-imdb-dataset-files-9.png)

- votes ≥ 10 : 176,223 (83.02%)
- votes ≥ 100 : 77,743 (36.63%)
- votes ≥ 1,000 : 25,560 (12.04%)
- votes ≥ 10,000 : 7,250 (3.42%)
- votes ≥ 100,000 : 1,504 (0.71%)
- votes ≥ 1,000,000 : 21 (0.01%)

## Notes minimales

Question : quelle est la note IMDb minimale d'un long métrage que vous devriez regarder si vous ne pouvez regarder que N longs métrages dans votre vie ?

Voici le graphique si on prend en compte tous les longs métrages qui ont une note :

![](/blog/images/2017/12/having-fun-with-imdb-dataset-files-10.png)

Si on prend en compte uniquement les longs métrages avec 100 votes ou plus :

![](/blog/images/2017/12/having-fun-with-imdb-dataset-files-11.png)

Et maintenant avec 10,000 votes ou plus :

![](/blog/images/2017/12/having-fun-with-imdb-dataset-files-12.png)

Tous les graphiques ont la même forme : plus on prend de films, moins on doit être strict/prudent sur la note minimale. C'est tout à fait logique.

Si on met tous les graphiques sur la même image, on voit clairement de quelle manière le nombre minimal de votes influence la note minimale :

![](/blog/images/2017/12/having-fun-with-imdb-dataset-files-13.png)

Plus le nombre de votes est élevé, moins il y a de longs métrages avec autant de votes. Autrement dit, on peut être moins strict/prudent sur la note minimale avec les films qui ont beaucoup de votes.

Mais soyons honnêtes, d'accord ? Vous ne verrez probablement pas plus de 5,000 longs métrages dans toute votre vie, à moins d'être cinéphile. Alors zoomons un peu :

![](/blog/images/2017/12/having-fun-with-imdb-dataset-files-14.png)

À cette échelle, on voit clairement que le nombre minimal de votes devient moins important : la note minimale ne descend pas jusqu'à 1 ; en fait, elle ne descend même pas en dessous de 7.5 pour la plupart des courbes et ne descend en dessous de ~6.5 pour aucune d'entre elles. Il semble que ce soit probablement une bonne idée d'éviter les longs métrages avec une note inférieure à 7 ou 8, selon le nombre de films.

Exemple 1. Disons que vous n'avez le temps de regarder que 1,500 longs métrages. Voici les notes minimales pour différents nombres minimaux de votes :

- votes ≥ 5 ⇒ note ≥ 9.20
- votes ≥ 10 ⇒ note ≥ 9.00
- votes ≥ 100 ⇒ note ≥ 8.20
- votes ≥ 1,000 ⇒ note ≥ 8.10
- votes ≥ 10,000 ⇒ note ≥ 7.70
- votes ≥ 25,000 ⇒ note ≥ 7.30
- votes ≥ 100,000 ⇒ note ≥ 4.70

![](/blog/images/2017/12/having-fun-with-imdb-dataset-files-15.png)

Exemple 2. Et pour 250 longs métrages ?

- votes ≥ 5 ⇒ note ≥ 9.70
- votes ≥ 10 ⇒ note ≥ 9.50
- votes ≥ 100 ⇒ note ≥ 8.80
- votes ≥ 1,000 ⇒ note ≥ 8.60
- votes ≥ 10,000 ⇒ note ≥ 8.30
- votes ≥ 25,000 ⇒ note ≥ 8.20
- votes ≥ 100,000 ⇒ note ≥ 8.10

![](/blog/images/2017/12/having-fun-with-imdb-dataset-files-16.png)

Au moment où j'écris ces lignes, tous les films du [Top 250 d'IMDb](http://www.imdb.com/chart/top) ont plus de 25,000 votes et une note de 8.0 ou plus. Si j'avais dû deviner, j'aurais donné une note minimale de 8.1 pour un maximum de 250 films à regarder et un minimum de 25'000 votes. L'écart vient probablement du fait que "seuls les votes des votants réguliers d'IMDb sont pris en compte lors de la création du top 250 à partir de la base de données complète des votes"<translated/>. Je n'ai aucun moyen de savoir quel vote vient des "votants réguliers d'IMDb"<translated/>. Cette information n'est pas incluse dans les fichiers de données d'IMDb.

## À faire

- vérifier s'il y a une corrélation entre les notes et le nombre de votes (graphique + régression)
- vérifier s'il y a une corrélation entre les notes et les années (graphique + régression)
