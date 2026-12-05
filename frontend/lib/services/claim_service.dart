import 'api_client.dart';

/// Réclamations / retours (3 jours après livraison) et signalement d'annonces.
class ClaimService {
  final ApiClient _client = ApiClient();

  /// [claimType] : DAMAGED, WRONG_ITEM, INCOMPLETE, NOT_AS_DESCRIBED ou DEFECTIVE.
  /// [kind] : CLAIM (toutes catégories) ou RETURN (Électronique défectueux).
  Future<void> submit({
    required String subOrderId,
    required String claimType,
    required String reason,
    required List<String> photoUrls,
    String kind = 'CLAIM',
  }) async {
    await _client.post('/api/return-requests', body: {
      'subOrderId': subOrderId,
      'reason': reason,
      'productCondition': claimType == 'DAMAGED' ? 'DAMAGED' : 'GOOD',
      'kind': kind,
      'claimType': claimType,
      'photoUrls': photoUrls,
    });
  }

  /// [reason] : PROHIBITED_PRODUCT, COUNTERFEIT, MISLEADING ou OTHER.
  Future<void> reportProduct(String productId, {required String reason, String? details}) async {
    await _client.post('/api/products/$productId/reports', body: {
      'reason': reason,
      if (details != null && details.isNotEmpty) 'details': details,
    });
  }
}
