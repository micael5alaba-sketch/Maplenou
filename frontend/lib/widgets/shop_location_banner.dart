import 'package:flutter/material.dart';

import '../models/shop_model.dart';
import '../services/api_client.dart';
import '../services/location_service.dart';
import '../services/shop_service.dart';
import '../theme/app_color_scheme.dart';

/// Tableau de bord vendeur : tant que la boutique n'a pas de position GPS, la livraison est facturée au tarif
/// forfaitaire et aucun livreur ne peut être affecté automatiquement. Le bandeau propose de la définir en un geste
/// depuis l'endroit où se trouve le vendeur.
class ShopLocationBanner extends StatefulWidget {
  const ShopLocationBanner({super.key});

  @override
  State<ShopLocationBanner> createState() => _ShopLocationBannerState();
}

class _ShopLocationBannerState extends State<ShopLocationBanner> {
  final _shopService = ShopService();
  final _locationService = LocationService();
  ShopModel? _shop;
  bool _saving = false;

  @override
  void initState() {
    super.initState();
    _shopService.getMine().then((shop) {
      if (mounted) setState(() => _shop = shop);
    }).catchError((_) {});
  }

  Future<void> _define() async {
    final accepted = await showDialog<bool>(
      context: context,
      builder: (dialogContext) => AlertDialog(
        title: const Text('Définir la position de la boutique'),
        content: const Text(
          'Placez-vous dans votre boutique, puis autorisez Maplenou à lire votre position. Elle sert à calculer le '
          'prix de livraison selon la distance et à trouver le livreur le plus proche.',
        ),
        actions: [
          TextButton(onPressed: () => Navigator.of(dialogContext).pop(false), child: const Text('Annuler')),
          TextButton(onPressed: () => Navigator.of(dialogContext).pop(true), child: const Text('Utiliser ma position')),
        ],
      ),
    );
    if (accepted != true) return;
    setState(() => _saving = true);
    try {
      final position = await _locationService.getCurrentPosition();
      final updated = await _shopService.updateMine(latitude: position.latitude, longitude: position.longitude);
      if (!mounted) return;
      setState(() => _shop = updated);
      _message('Position de la boutique enregistrée.');
    } on LocationException catch (e) {
      _message(e.message);
    } on ApiException catch (e) {
      _message(e.message);
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  void _message(String text) {
    if (!mounted) return;
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(SnackBar(content: Text(text)));
  }

  @override
  Widget build(BuildContext context) {
    final shop = _shop;
    if (shop == null || shop.hasLocation) return const SizedBox.shrink();
    final colors = context.colors;
    return Container(
      margin: const EdgeInsets.only(top: 16),
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: Colors.orange.withValues(alpha: 0.12),
        borderRadius: BorderRadius.circular(14),
        border: Border.all(color: Colors.orange.withValues(alpha: 0.5)),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              const Icon(Icons.location_off_rounded, color: Colors.orange),
              const SizedBox(width: 8),
              Expanded(
                child: Text(
                  'Position de la boutique manquante',
                  style: TextStyle(fontWeight: FontWeight.bold, color: colors.textDark),
                ),
              ),
            ],
          ),
          const SizedBox(height: 8),
          Text(
            'Sans position GPS, vos clients paient un tarif de livraison forfaitaire et les livreurs ne peuvent pas '
            'vous être affectés automatiquement. Définissez-la en un geste.',
            style: TextStyle(fontSize: 13, height: 1.4, color: colors.textMuted),
          ),
          const SizedBox(height: 12),
          SizedBox(
            width: double.infinity,
            child: FilledButton.icon(
              onPressed: _saving ? null : _define,
              icon: const Icon(Icons.my_location_rounded),
              label: Text(_saving ? 'Enregistrement...' : 'Définir la position de ma boutique'),
            ),
          ),
        ],
      ),
    );
  }
}
