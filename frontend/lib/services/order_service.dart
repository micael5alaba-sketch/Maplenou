import '../models/order_model.dart';
import 'api_client.dart';
import 'reseller_service.dart';

/// `order/OrderController.java` — création et consultation des commandes
/// acheteur (`/api/orders`).
class OrderService {
  final _client = ApiClient();

  /// Passe une commande à partir du panier courant. Le paiement réel
  /// (FedaPay/Stripe) est explicitement reporté (`CLAUDE.md` §7) : la
  /// commande est créée avec le statut `CREATED`, pas encore `PAID`.
  Future<OrderModel> placeOrder({required String addressId, String? paymentCountry}) async {
    // Jetons du programme partenaire (clics sur des liens revendeurs) : le serveur ignore les expirés.
    final tokens = await ResellerService().attributionTokens();
    final data = await _client.post(
      '/api/orders',
      body: {
        'addressId': addressId,
        'paymentCountry': ?paymentCountry,
        if (tokens.isNotEmpty) 'attributionTokens': tokens,
      },
    ) as Map<String, dynamic>;
    return OrderModel.fromJson(data);
  }

  /// Annulation libre d'une commande tant qu'aucun vendeur ne l'a acceptée (remboursement intégral).
  Future<void> cancelOrder(String orderId) async {
    await _client.patch('/api/orders/$orderId/cancel');
  }

  /// Demande d'annulation après l'acceptation du vendeur : examinée par Maplenou selon l'état de préparation.
  Future<void> requestCancellation({required String subOrderId, required String reason}) async {
    await _client.post('/api/cancellation-requests', body: {'subOrderId': subOrderId, 'reason': reason});
  }

  Future<OrderModel> getOrder(String orderId) async {
    final data = await _client.get('/api/orders/$orderId') as Map<String, dynamic>;
    return OrderModel.fromJson(data);
  }

  /// Mes commandes (`GET /api/orders`, paginé — `OrderSummaryResponse`,
  /// pas de détail par sous-commande, voir `OrderModel.fromJson`).
  Future<List<OrderModel>> listMyOrders({int size = 20}) async {
    final data = await _client.get('/api/orders', query: {'size': '$size'}) as Map<String, dynamic>;
    final content = data['content'] as List<dynamic>? ?? [];
    return content.map((json) => OrderModel.fromJson(json as Map<String, dynamic>)).toList();
  }

  /// Nombre de commandes en cours (`GET /api/orders/summary`) — utilisé
  /// pour le badge "N en cours" sur "Mes commandes" du profil.
  Future<int> getOngoingCount() async {
    final data = await _client.get('/api/orders/summary') as Map<String, dynamic>;
    return data['ongoing'] as int? ?? 0;
  }
}
