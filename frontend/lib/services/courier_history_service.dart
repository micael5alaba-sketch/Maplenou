import '../models/courier_history_model.dart';
import 'courier_delivery_service.dart';
import 'courier_earnings_service.dart';

/// Historique livreur : livraisons terminées/échouées
/// (`CourierDeliveryService.getMyDeliveries`) et gains versés
/// (`CourierEarningsService` — "Paiements" ne montre que les gains déjà
/// marqués `PAID` par un admin via `PATCH /api/admin/courier-earnings/{id}/paid`,
/// voir `CourierEarningService` côté backend).
class CourierHistoryService {
  final _deliveryService = CourierDeliveryService();
  final _earningsService = CourierEarningsService();

  Future<CourierHistoryModel> getHistory() async {
    final deliveriesFuture = _deliveryService.getMyDeliveries();
    final earningsFuture = _earningsService.getEarnings();
    deliveriesFuture.ignore();
    earningsFuture.ignore();
    final deliveries = await deliveriesFuture;
    final earnings = await earningsFuture;
    final earningByDelivery = {for (final e in earnings) e.deliveryId: e};

    final completed = <RideHistoryItem>[];
    final cancelled = <RideHistoryItem>[];

    final finished = deliveries.where((d) => d.status == 'DELIVERED' || d.status == 'FAILED').toList();
    // Adresses d'arrivée demandées par lots de 8 en parallèle (avant : une course après l'autre, N appels à la suite).
    final destinations = <String, String>{};
    for (var i = 0; i < finished.length; i += 8) {
      final batch = finished.skip(i).take(8).toList();
      final labels = await Future.wait(batch.map((d) async {
        try {
          final navigation = await _deliveryService.getNavigation(d.id);
          return navigation.dropoff.address;
        } catch (_) {
          // Historique quand même affiché même si l'adresse ne charge pas.
          return d.orderNumber;
        }
      }));
      for (var k = 0; k < batch.length; k++) {
        destinations[batch[k].id] = labels[k];
      }
    }

    for (final delivery in finished) {
      final String toLabel = destinations[delivery.id] ?? delivery.orderNumber;

      final earning = earningByDelivery[delivery.id];
      final item = RideHistoryItem(
        dateTime: delivery.deliveredAt ?? delivery.createdAt,
        amount: earning?.amount ?? 0,
        fromLabel: delivery.shopName,
        toLabel: toLabel,
        cancelled: delivery.status == 'FAILED',
        cancelReason: delivery.status == 'FAILED' ? delivery.notes : null,
      );

      if (delivery.status == 'FAILED') {
        cancelled.add(item);
      } else {
        completed.add(item);
      }
    }

    final payments = earnings
        .where((e) => e.status == 'PAID')
        .map((e) => CourierPaymentModel(
              reference: '#${e.id.substring(0, 6).toUpperCase()}',
              date: e.paidAt ?? e.createdAt,
              amount: e.amount,
            ))
        .toList();

    return CourierHistoryModel(completedRides: completed, payments: payments, cancelledRides: cancelled);
  }
}
