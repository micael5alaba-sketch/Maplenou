import 'package:shared_preferences/shared_preferences.dart';

/// Dernière réponse du catalogue gardée sur l'appareil : l'accueil s'affiche aussitôt avec ce qu'on avait vu
/// la fois précédente, pendant que les données fraîches arrivent en arrière-plan.
class CatalogCache {
  static final Map<String, String> _memory = {};

  static Future<String?> read(String key) async {
    final inMemory = _memory[key];
    if (inMemory != null) return inMemory;
    try {
      final prefs = await SharedPreferences.getInstance();
      final stored = prefs.getString('catalog_cache_$key');
      if (stored != null) _memory[key] = stored;
      return stored;
    } catch (_) {
      return null;
    }
  }

  static Future<void> write(String key, String body) async {
    _memory[key] = body;
    try {
      final prefs = await SharedPreferences.getInstance();
      await prefs.setString('catalog_cache_$key', body);
    } catch (_) {
      // Le cache est un confort : s'il échoue, l'application fonctionne comme avant.
    }
  }
}
