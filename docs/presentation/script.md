# Script de la présentation (v3)

Le texte à dire, page par page, pour [fiq-presentation-v3.html](fiq-presentation-v3.html). Environ **12 minutes**, dont 3 de démonstration. Si vous n'avez que 10 minutes, raccourcissez la page 2 : gardez l'histoire, le chiffre de 49 % et la question.

**En gras** : les phrases à dire presque mot pour mot. *En italique* : ce que vous faites, sans le dire. Le reste peut être dit avec vos propres mots.

Touches : flèche droite pour avancer, flèche gauche pour revenir, `N` pour les notes.

## Avant d'entrer

1. Lancez `./scripts/share.sh`, puis `./scripts/check.sh` : il doit afficher `Ready.`
2. Ouvrez deux onglets : la présentation, et fiQ en français, connecté avec `nadia@demo.fiq.test`, sur *Démonstration en direct*.
3. Lancez le scénario une fois pour réveiller les services, puis cliquez sur *Nouveau compte*.
4. Ouvrez une troisième fenêtre, privée, sur *Vérifier un message*.

---

## 1. Titre (45 s)

*Attendez le silence, regardez le jury, puis commencez.*

Bonjour à toutes et à tous. Je m'appelle Youssef Laayadi, et je vous présente fiQ.

En darija, « fi9 », c'est ce qu'on dit à quelqu'un qui dort : « réveille-toi ! ». On le dit aussi à quelqu'un qui est en train de se faire avoir. C'est exactement le rôle de ce projet : réveiller la bonne personne, au bon moment, juste avant que l'argent parte.

*Montrez le message suspect sur l'écran.*

Regardez ce petit message : « Sifet lia lcode », envoie-moi le code. Trois mots, et un compte peut être vidé. Il ne ressemble pas à une attaque informatique. Il ressemble à un message d'ami.

fiQ protège les virements, pour les banques du Maroc. Et toute l'idée tient en deux phrases.

**Chaque banque voit un paiement. fiQ voit l'arnaque.**

## 2. D'où vient l'idée ? Contexte et problématique (2 min 30)

**L'histoire (1 min)**

D'où vient l'idée ? D'une histoire que beaucoup de familles pourraient raconter. Appelons cette personne Salma.

Il est 20 h. Salma est chez elle. Son téléphone vibre : « Votre compte est en danger. Virez 2 000 dirhams ici pour le protéger. »

Elle a peur de perdre ses économies. Le message est urgent, alors elle n'appelle personne. À 20 h 10, elle ouvre l'application de sa banque et fait le virement elle-même, avec son vrai mot de passe.

*Ralentissez.*

À 20 h 11, sa banque accepte. Et sa banque n'a pas fait d'erreur : c'est la bonne cliente, le bon téléphone, le bon mot de passe. Tout paraît normal.

Le lendemain, Salma comprend et porte plainte. Trop tard : l'argent a déjà changé de mains.

*Si vous ou un proche avez vraiment vécu une situation semblable, racontez-la ici en deux phrases. Sinon, passez directement à la suite.*

**Les chiffres (30 s)**

Salma est inventée, mais la méthode est réelle. En 2025, au Maroc, il y a eu **982 plaintes** pour fraude aux paiements, et **21,3 millions de dirhams** de pertes déclarées. Et ce n'est que la partie visible, car toutes les victimes ne portent pas plainte.

Le chiffre le plus important est le dernier : **49 % des arnaques se terminent en moins de 30 minutes.** Une plainte déposée le lendemain arrive donc souvent après la bataille.

**Le vrai problème (45 s)**

Pourquoi est-ce si difficile à arrêter ? Pour trois raisons.

- **La banque ne voit rien d'anormal.** On n'a pas piraté le compte de Salma, on a trompé Salma.
- **L'alerte arrive trop tard.** On signale après avoir payé, rarement avant.
- **Chacun est seul.** Si trois personnes de trois banques paient le même escroc, chaque banque ne voit qu'un petit virement ordinaire. Personne ne voit les trois ensemble.

C'est là qu'est née l'idée de fiQ : l'information existe déjà, mais elle est éparpillée. Il suffit de la relier assez vite.

*Regardez le jury, puis posez la question lentement.*

**Comment une banque peut-elle arrêter un virement que son propre client veut faire ?**

*Laissez deux secondes de silence.*

## 3. Plan (15 s)

Je vais y répondre en cinq parties : le projet, le business, la technique, une démonstration en direct, puis la conclusion.

## 4. Le projet fiQ (1 min)

**fiQ est un réseau d'alerte entre les banques et leurs clients.** Il fait trois choses.

- **Reconnaître.** Le citoyen envoie un message suspect, un lien, un RIB, une capture ou une note vocale. fiQ répond clairement, avec ses raisons, même en darija.
- **Relier.** Trois inconnus signalent la même chose : c'est une campagne possible, et un humain la confirme ou la rejette. Un même compte payé depuis plusieurs banques est aussi repéré.
- **Réveiller.** La banque avertit son client, ou suspend le virement, avant que l'argent parte.

**fiQ conseille, la banque décide.** Un signalement n'est jamais présenté comme une preuve, et personne n'est suivi en cachette.

## 5. Business model (50 s)

**La banque est le client, le citoyen est la source.**

Le citoyen vérifie gratuitement, et ses signalements rendent le réseau plus utile. La banque paie un abonnement, selon le nombre de virements vérifiés.

Elle se connecte par une API, sans matériel à installer. Elle commence par un essai gratuit, puis un pilote accompagné.

En une phrase : une banque paie pour savoir, avant chaque virement, si le compte qui reçoit l'argent est dangereux.

## 6. fiQ et les autres solutions (50 s)

Des solutions existent déjà, et elles sont utiles. L'antifraude d'une banque ne voit que ses propres clients. Truecaller s'occupe des appels. E-Blagh reçoit les signalements pour la police.

*Montrez la ligne « Un compte vu dans trois banques ».*

Mais si un même compte reçoit de l'argent depuis trois banques, chaque banque ne voit que son morceau. fiQ voit l'ensemble.

**Notre différence : relier le message reçu et le virement qui suit.** Et l'idée marche ailleurs : en Inde, MuleHunter.AI aide déjà les banques à repérer les comptes suspects.

fiQ complète ces outils, il ne les remplace pas.

## 7. Business plan (50 s)

Nous avançons en trois étapes.

- **D'abord un pilote gratuit** avec une seule banque, pendant six mois. On avertit le client sans rien bloquer, et on mesure aussi les fausses alertes.
- **Ensuite le réseau**, avec plusieurs banques et des abonnements.
- **Enfin l'extension** au paiement mobile et au commerce en ligne.

Le prix prévu est d'environ un centime par virement vérifié. Pour un million de virements par mois, cela fait 10 000 dirhams par banque.

**Ce sont des hypothèses : aucun accord n'est signé.** Le pilote sert justement à les vérifier.

## 8. Architecture technique (45 s)

*Suivez le schéma de gauche à droite.*

À gauche, ceux qui demandent : le citoyen avec l'application web, la banque avec son API. Au milieu, une seule porte d'entrée, puis sept services. Chacun garde ses propres données, et si l'un tombe, les autres continuent. À droite, une réponse expliquée.

**Le moteur de fiQ répond d'abord. L'IA externe n'est appelée que s'il hésite**, et fiQ fonctionne aussi sans elle.

## 9. Technologies utilisées (30 s)

Une technologie par besoin : React pour l'interface, Java et Spring Boot pour les services, RabbitMQ pour les échanges, PostgreSQL et Redis pour les données, Docker pour tout lancer.

Je ne vais pas tout lire. **L'important : le projet entier tourne sur cet ordinateur portable.**

Assez parlé, je vous montre.

## 10. Démonstration en direct (3 min)

J'ouvre fiQ maintenant. Vous pouvez l'ouvrir avec moi : scannez le code, puis touchez « Visit Site ».

*Laissez le code affiché 15 secondes, puis passez à l'onglet fiQ.*

**Une banque paie (1 min 30)**

*Cliquez sur « Lancer le scénario ». Il dure environ 30 secondes : parlez pendant qu'il avance.*

- *Trois premiers paiements :* Voici quatre banques et un compte que personne ne connaît. Trois clients le paient. Chaque paiement, vu seul, paraît ordinaire.
- *Quatrième paiement :* Regardez la quatrième banque. **Personne n'a encore rien signalé, et pourtant fiQ demande au client de vérifier.** Il a vu des inconnus de plusieurs banques payer le même nouveau compte.
- *Après le signalement :* Quelqu'un signale le message. Maintenant fiQ conseille de suspendre le paiement, et les premières banques savent quel client rappeler.

Les banques et les clients sont inventés. Les réponses, elles, viennent du vrai moteur.

**Un message arrive (45 s)**

*Passez à la fenêtre « Vérifier un message », collez ce texte, puis cliquez sur « Vérifier » :*

> khoya sift lia dak lcode li wslek, rah dkhelt nmertek b lghalat daba

Ce message demande un code reçu par SMS, en darija. fiQ donne le risque, les raisons, et quoi faire.

**À votre tour (45 s)**

Collez un message bizarre que vous avez vraiment reçu, en retirant vos informations personnelles. Qui veut nous dire ce que fiQ a répondu ?

*Si une réponse est fausse, dites-le simplement : « fiQ peut se tromper. C'est pour cela qu'il donne ses raisons, et qu'un humain confirme les campagnes. »*

*Revenez à la présentation.*

## 11. Conclusion et perspectives (45 s)

Ce qu'il faut retenir : les banques voient plus loin que leurs propres clients, les citoyens vérifient gratuitement, et le moteur est à nous, il répond même sans IA étrangère.

Les prochaines étapes : une banque pilote, de vrais messages pour améliorer le moteur, et l'avis de la CNDP sur les données personnelles.

Je reviens à ma question du début. Comment arrêter un virement que le client veut faire ?

**En sachant ce que les autres ont déjà vu.**

## 12. Merci (10 s)

Merci pour votre attention. Je suis prêt pour vos questions.

*Laissez cette page affichée : le code permet d'essayer fiQ pendant les questions. Pour réviser : [technical-questions.md](technical-questions.md).*

---

## Si quelque chose se passe mal

| Problème | Ce que vous faites |
| --- | --- |
| Le lien des téléphones ne marche pas | Continuez sur votre ordinateur, avec http://localhost:8088 |
| Le scénario est lent | Expliquez ce que chaque banque voit en attendant |
| fiQ ne répond plus | Racontez les trois moments avec la page 4, sans vous excuser longtemps |
| Il reste 5 minutes seulement | Gardez les pages 1, 2, 4, 5, la première partie de la 10, et la 11 |

## À ne jamais dire

- « fiQ bloque les arnaques » : il conseille, et la banque décide.
- « fiQ récupère l'argent » : personne ne peut le garantir.
- « Des banques utilisent fiQ » : ce sont des banques de démonstration.
