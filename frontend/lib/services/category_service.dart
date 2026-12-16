import 'dart:convert';

import 'package:http/http.dart' as http;

import '../config/api_config.dart';
import '../models/category_model.dart';
import 'catalog_cache.dart';

/// Fetches root categories from the Spring Boot backend
/// (`GET /api/categories`).
class CategoryService {
  static const _cacheKey = 'categories';

  /// Dernières catégories vues sur cet appareil (affichage immédiat), ou null si aucune.
  Future<List<CategoryModel>?> getCachedCategories() async {
    final body = await CatalogCache.read(_cacheKey);
    if (body == null) return null;
    try {
      return _parse(body);
    } catch (_) {
      return null;
    }
  }

  Future<List<CategoryModel>> getCategories() async {
    final uri = Uri.parse('${ApiConfig.baseUrl}/api/categories');
    final response = await http.get(uri).timeout(
      const Duration(seconds: 45),
      onTimeout: () => throw Exception('Le serveur ne répond pas (délai dépassé)'),
    );

    if (response.statusCode != 200) {
      throw Exception('Échec du chargement des catégories (${response.statusCode})');
    }

    final categories = _parse(response.body);
    CatalogCache.write(_cacheKey, response.body);
    return categories;
  }

  List<CategoryModel> _parse(String body) {
    final data = jsonDecode(body) as List<dynamic>;
    return data
        .map((json) => CategoryModel.fromJson(json as Map<String, dynamic>))
        .where((category) => category.active)
        .toList();
  }
}
