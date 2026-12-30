/// Les photos envoyées par les vendeurs sont stockées en grand format (souvent plusieurs Mo). Les afficher telles
/// quelles dans une liste force le téléphone à décoder des dizaines d'images énormes : l'écran se fige, les touches
/// ne répondent plus. Pour une image Cloudinary, on demande donc une version réduite (largeur, format et qualité
/// automatiques) ; toute autre adresse est laissée telle quelle.
String optimizeImageUrl(String url, {int width = 500}) {
  const marker = '/image/upload/';
  if (!url.contains('res.cloudinary.com') || !url.contains(marker)) return url;
  if (RegExp(r'/image/upload/[^/]*(w_\d+|f_auto)').hasMatch(url)) return url; // déjà transformée
  return url.replaceFirst(marker, '${marker}f_auto,q_auto,w_$width,c_limit/');
}
