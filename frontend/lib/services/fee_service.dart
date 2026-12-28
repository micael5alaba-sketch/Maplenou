import 'api_client.dart';

/// `GET /api/fees` : frais de service par commande (150 FCFA au lancement, modifiables par l'administration).
/// Affichés dans le panier et au paiement, avant la confirmation : l'acheteur ne découvre jamais ces frais après.
class FeeService {
  /// Valeur de lancement, utilisée seulement si le serveur ne répond pas (le montant réellement facturé est
  /// toujours calculé et confirmé côté serveur).
  static const num defaultServiceFee = 150;

  static num? _cached;

  Future<num> getServiceFee() async {
    final cached = _cached;
    if (cached != null) return cached;
    try {
      final data = await ApiClient().get('/api/fees') as Map<String, dynamic>;
      return _cached = (data['serviceFee'] as num?) ?? defaultServiceFee;
    } catch (_) {
      return defaultServiceFee;
    }
  }
}
