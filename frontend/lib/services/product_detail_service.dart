import 'dart:math';

import '../models/delivery_info_model.dart';
import '../models/product_detail_model.dart';
import '../models/product_model.dart';
import '../models/product_spec_entry.dart';
import '../models/product_variant_model.dart';
import '../models/review_model.dart';
import 'delivery_pricing_service.dart';
import 'product_service.dart';
import 'review_service.dart';

/// Assemble la fiche produit affichée par [ProductDetailsScreen] : variantes,
/// images, description et spécifications viennent du vrai backend
/// (`GET /api/products/{slug}`, `ProductService.getProductDetail`) ; avis
/// réels aussi (`ReviewService`). Le frais de livraison vient du palier le
/// moins cher du barème (`GET /api/delivery-pricing-tiers`) — aucune adresse
/// n'est encore choisie à ce stade du parcours. Seuls les délais textuels, la
/// politique de retour et les badges (`Bio`/`Artisanal`/...) restent
/// décoratifs — le backend n'a pas de champ équivalent et ce n'est pas
/// bloquant pour l'achat.
class ProductDetailService {
  final _productService = ProductService();
  final _reviewService = ReviewService();
  final _deliveryPricingService = DeliveryPricingService();

  // Utilisé uniquement si /api/delivery-pricing-tiers est injoignable.
  static const num _fallbackDeliveryFee = 1500;

  Future<ProductDetailModel> buildDetail(
    ProductModel product, {
    List<ProductModel> catalog = const [],
  }) async {
    // Les trois appels partent EN MÊME TEMPS (avant, ils s'enchaînaient : le temps d'ouverture s'additionnait).
    final detailFuture = _productService.getProductDetail(product.slug);
    final reviewsFuture = _reviewService.getProductReviews(product.id).then<List<ReviewModel>>((r) => r).catchError(
          // La fiche produit doit s'afficher même si les avis échouent à charger.
          (_) => const <ReviewModel>[],
        );
    final feeFuture = _cheapestDeliveryFee();
    detailFuture.ignore(); // erreur rattrapée plus bas par l'await
    reviewsFuture.ignore(); // erreur rattrapée plus bas par l'await
    feeFuture.ignore(); // erreur rattrapée plus bas par l'await
    final detailJson = await detailFuture;

    final images = (detailJson['images'] as List<dynamic>? ?? [])
        .map((json) => (json as Map<String, dynamic>)['url'] as String)
        .toList();
    final variants = (detailJson['variants'] as List<dynamic>? ?? [])
        .map((json) => ProductVariantModel.fromJson(json as Map<String, dynamic>))
        .toList();
    final specifications = (detailJson['specifications'] as List<dynamic>? ?? [])
        .map((json) => ProductSpecEntry(
              label: (json as Map<String, dynamic>)['label'] as String,
              value: json['value'] as String,
            ))
        .toList();

    final reviews = await reviewsFuture;

    final related = catalog.where((p) => p.id != product.id).take(6).toList();

    final num deliveryFee = await feeFuture;

    return ProductDetailModel(
      id: detailJson['id'] as String,
      name: detailJson['name'] as String,
      shopId: detailJson['shopId'] as String,
      shopName: detailJson['shopName'] as String? ?? 'Boutique',
      shopSlug: detailJson['shopSlug'] as String? ?? '',
      images: images.isEmpty && product.imageUrl != null ? [product.imageUrl!] : images,
      badges: _mockBadges(product),
      // Prix paye par l'acheteur (commission incluse) ; repli sur le prix de base d'un ancien backend.
      price: ((detailJson['displayPrice'] ?? detailJson['basePrice']) as num),
      oldPrice: (detailJson['displayOldPrice'] ?? detailJson['oldPrice']) as num?,
      rating: product.rating,
      reviewCount: product.reviewCount,
      variants: variants,
      description: detailJson['description'] as String? ?? '',
      specifications: specifications,
      delivery: DeliveryInfoModel(
        standardDelay: '3 à 5 jours ouvrés',
        expressDelay: '24h (Grand Lomé uniquement)',
        deliveryFee: deliveryFee,
        returnPolicy: 'Retour gratuit sous 30 jours après livraison',
      ),
      reviews: reviews,
      relatedProducts: related,
    );
  }

  // Le barème de livraison change rarement : on le garde 10 minutes au lieu de le redemander à chaque fiche.
  static num? _cachedFee;
  static DateTime? _cachedFeeAt;

  Future<num> _cheapestDeliveryFee() async {
    final at = _cachedFeeAt;
    final cached = _cachedFee;
    if (cached != null && at != null && DateTime.now().difference(at) < const Duration(minutes: 10)) return cached;
    try {
      final cheapest = await _deliveryPricingService.getCheapestPrice();
      if (cheapest != null) {
        _cachedFee = cheapest;
        _cachedFeeAt = DateTime.now();
        return cheapest;
      }
    } catch (_) {
      // Barème de livraison injoignable : on garde le repli plutôt que de bloquer l'affichage de la fiche produit.
    }
    return _fallbackDeliveryFee;
  }

  /// Deterministic pseudo-random pick (seeded on the product id) so the
  /// same product always shows the same badges — there's no backend field
  /// driving this yet.
  List<String> _mockBadges(ProductModel product) {
    final pool = ['Bio', 'Artisanal', 'Nouveau', 'Promotion'];
    final rnd = Random(product.id.hashCode);
    final count = 1 + rnd.nextInt(2);
    return (pool..shuffle(rnd)).take(count).toList();
  }
}
