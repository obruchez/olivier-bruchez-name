<!-- translation="auto" of="6fdb0ff30003" -->
C'est quelque chose qui devrait être évident, mais j'ai réussi à perdre plusieurs jours sur ce problème. Je voulais installer Debian sur mon tout nouveau serveur mini-ITX (sans lecteur CD/DVD, seulement plusieurs ports USB et un disque SSD), mais je n'avais qu'une machine Windows à disposition. Voici les étapes que j'ai suivies :

1. Télécharger [NTRawrite](http://ntrawrite.sourceforge.net/).
2. Télécharger [syslinux](http://www.kernel.org/pub/linux/utils/boot/syslinux/). Le fichier dont vous avez besoin est syslinux.exe. Il se trouve dans le dossier "win32" de l'archive ZIP que vous avez téléchargée.
3. Télécharger un installeur Debian, par exemple l'[installeur actuel pour Lenny](ftp://ftp.debian.org/debian/dists/lenny/main/installer-i386/current/images/hd-media/boot.img.gz).
4. Télécharger une image ISO "netinst" pour Debian, par exemple l'[image la plus récente](http://ftp.acc.umu.se/cdimage/release/current/i386/iso-cd/debian-500-i386-netinst.iso).
5. Décompresser boot.img.gz.
6. Formater votre clé USB, en FAT16 si possible.
7. Utiliser NTRawrite pour écrire boot.img sur la clé USB. Il suffit de lancer NTRawrite.exe, d'entrer "boot.img" et la lettre de lecteur de la clé USB. Cette étape peut être assez lente.
8. Utiliser syslinux pour rendre la clé USB bootable. Il suffit de lancer syslinux.exe avec "-f e:" comme argument (remplacer "e" par la lettre de lecteur de la clé USB).
9. "Retirer en toute sécurité" la clé USB et la rebrancher (je ne suis pas sûr que cette étape soit obligatoire/utile).
10. Copier l'image ISO sur la clé USB.
11. "Retirer en toute sécurité" la clé USB à nouveau. Voilà. Elle est prête.

Si, pour une raison ou une autre, vous n'arrivez pas à booter sur votre clé USB, essayez de la formater avec [HP USB Disk Storage Format Tool](http://www.google.com/search?q=HP+USB+Disk+Storage+Format+Tool). Cela pourrait aider.
