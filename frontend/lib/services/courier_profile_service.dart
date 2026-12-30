import '../models/courier_profile_model.dart';
import 'courier_delivery_service.dart';
import 'courier_earnings_service.dart';
import 'courier_review_service.dart';
import 'user_service.dart';

/// `GET /api/users/me` + `CourierDeliveryService` + `CourierEarningsService`
/// + `CourierReviewService` pour l'identité/solde/nombre de livraisons/note
/// réels. `levelLabel` reste un libellé générique et `yearsExperience` reste
/// `null` : aucun champ backend équivalent n'existe pour l'ancienneté d'un
/// compte `DELIVERY_AGENT`.
class CourierProfileService {
  final _userService = UserService();
  final _deliveryService = CourierDeliveryService();
  final _earningsService = CourierEarningsService();
  final _reviewService = CourierReviewService();

  Future<CourierProfileModel> getProfile() async {
    // Tout part en même temps ; la note n'attend que l'identifiant du compte.
    final userFuture = _userService.getCurrentUser();
    final deliveriesFuture = _deliveryService.getMyDeliveries();
    final balanceFuture = _earningsService.getAvailableBalance();
    final ratingFuture = userFuture.then<double?>((user) async {
      try {
        final summary = await _reviewService.getRatingSummary(user.id);
        return summary.reviewCount > 0 ? summary.averageRating : null;
      } catch (_) {
        return null;
      }
    });

    userFuture.ignore(); // erreur rattrapée plus bas par l'await

    deliveriesFuture.ignore(); // erreur rattrapée plus bas par l'await

    balanceFuture.ignore(); // erreur rattrapée plus bas par l'await

    ratingFuture.ignore(); // erreur rattrapée plus bas par l'await

    final user = await userFuture;
    final deliveries = await deliveriesFuture;
    final availableBalance = await balanceFuture;
    final double? rating = await ratingFuture;

    return CourierProfileModel(
      fullName: user.fullName,
      levelLabel: 'Livreur',
      isVerified: user.phoneVerified,
      rating: rating,
      deliveriesCount: deliveries.where((d) => d.status == 'DELIVERED').length,
      availableBalance: availableBalance,
    );
  }
}
