import '../models/wallet_model.dart';
import 'api_client.dart';
import 'payout_service.dart';
import 'review_service.dart';
import 'shop_service.dart';

/// Assemble le portefeuille vendeur depuis trois sources réelles : solde
/// disponible (`GET /api/sellers/me/kpis`), reversements + moyens de
/// paiement (`PayoutService`), et note moyenne boutique (`ReviewService`).
class WalletService {
  final _client = ApiClient();
  final _payoutService = PayoutService();
  final _shopService = ShopService();
  final _reviewService = ReviewService();

  Future<WalletModel> getWallet() async {
    // Tout part en même temps (avant : cinq appels l'un après l'autre).
    final shopFuture = _shopService.getMine();
    final kpiFuture = _client.get('/api/sellers/me/kpis');
    final withdrawalsFuture = _payoutService.listMyPayouts();
    final methodsFuture = _payoutService.getPayoutMethods();
    final ratingFuture = shopFuture.then<double>((shop) async {
      if (shop == null) return 0;
      try {
        return await _reviewService.getShopAverageRating(shop.id);
      } catch (_) {
        // Le portefeuille doit s'afficher même si la note échoue à charger.
        return 0;
      }
    });

    shopFuture.ignore(); // erreur rattrapée plus bas par l'await

    kpiFuture.ignore(); // erreur rattrapée plus bas par l'await

    withdrawalsFuture.ignore(); // erreur rattrapée plus bas par l'await

    methodsFuture.ignore(); // erreur rattrapée plus bas par l'await

    ratingFuture.ignore(); // erreur rattrapée plus bas par l'await

    final shop = await shopFuture;
    if (shop == null) {
      throw StateError('Portefeuille consulté sans boutique créée — ne devrait pas arriver ici.');
    }
    final kpiData = await kpiFuture as Map<String, dynamic>;
    final withdrawals = await withdrawalsFuture;
    final paymentMethods = await methodsFuture;
    final double averageRating = await ratingFuture;

    final paid = withdrawals.where((w) => w.status == WithdrawalStatus.completed);
    final pending = withdrawals.where((w) => w.status == WithdrawalStatus.pending);

    return WalletModel(
      availableBalance: kpiData['availableBalance'] as num,
      paymentMethods: paymentMethods,
      totalPaidOut: paid.fold<num>(0, (sum, w) => sum + w.amount),
      paidPayoutsCount: paid.length,
      pendingAmount: pending.fold<num>(0, (sum, w) => sum + w.amount),
      averageRating: averageRating,
      withdrawals: withdrawals,
    );
  }
}
