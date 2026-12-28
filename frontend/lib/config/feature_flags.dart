/// Fonctions mises de côté au lancement (mise à jour des frais V2) : désactivées, jamais supprimées.
class FeatureFlags {
  FeatureFlags._();

  /// Programme partenaire revendeur : masqué au lancement de janvier 2027, à réactiver plus tard.
  static const bool resellerProgram = false;

  /// Demande de changement de catégorie par le vendeur : au lancement, le vendeur contacte le support et
  /// l'administrateur fait la correction.
  static const bool sellerCategoryChangeRequest = false;
}
