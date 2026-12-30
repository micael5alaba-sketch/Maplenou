import 'dart:async';
import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;

import '../config/api_config.dart';
import '../navigation.dart';
import '../screens/login_screen.dart';
import 'token_storage.dart';

/// Erreur levée pour toute réponse HTTP non 2xx, avec le message renvoyé par
/// le backend (`ErrorResponse.message`, voir `GlobalExceptionHandler`).
class ApiException implements Exception {
  final int statusCode;
  final String message;

  ApiException(this.statusCode, this.message);

  @override
  String toString() => message;
}

/// Client HTTP central pour tous les appels authentifiés au backend.
///
/// Injecte automatiquement `Authorization: Bearer <token>` depuis
/// [TokenStorage], uniformise timeout/décodage JSON/erreurs, et gère
/// l'expiration de session : un 401 déclenche une tentative de
/// rafraîchissement (`POST /api/auth/refresh`) puis, en cas d'échec,
/// déconnecte et redirige vers [LoginScreen].
class ApiClient {
  ApiClient._internal();
  static final ApiClient _instance = ApiClient._internal();
  factory ApiClient() => _instance;

  final _tokenStorage = TokenStorage();

  /// Un seul client HTTP pour toute l'application : la connexion sécurisée au serveur est réutilisée d'un appel à l'autre
  /// (sinon chaque appel refait la négociation TLS, plusieurs secondes de plus sur un réseau mobile).
  static http.Client _httpClient = http.Client();

  /// Pour les tests : remplace le client HTTP par un faux.
  static set httpClientForTest(http.Client client) => _httpClient = client;

  /// Large : un serveur Render qui se réveille met plus de 8 s à répondre ; mieux vaut attendre que d'échouer.
  static const _timeout = Duration(seconds: 45);

  /// Appel de rafraîchissement en cours, partagé par tous les appelants
  /// concurrents — indispensable depuis que le backend applique une rotation
  /// stricte à usage unique sur les refresh tokens (F-02, pentest du
  /// 21/10/2026) : sans cette mise en commun, un écran qui lance plusieurs
  /// requêtes en parallèle juste après l'expiration du token d'accès
  /// présentait le MÊME refresh token plusieurs fois au backend, qui traitait
  /// ça comme un rejeu et révoquait toute la session (déconnexion en plein
  /// milieu d'une action, ex. ajout de produit).
  Future<bool>? _refreshInFlight;

  /// Réponses GET récentes : revenir sur un écran qu'on vient de quitter est instantané. Durée volontairement
  /// courte, et tout le cache est vidé dès qu'une écriture (POST/PUT/PATCH/DELETE) est faite, pour ne jamais
  /// montrer une donnée que l'utilisateur vient de modifier.
  static const _getCacheTtl = Duration(seconds: 8);
  static const _liveSegments = ['unread', 'notification', 'available', 'tracking', 'location', 'presence', 'messages'];
  final Map<String, ({DateTime at, dynamic data})> _getCache = {};
  final Map<String, Future<dynamic>> _getInFlight = {};

  /// À appeler à la connexion et à la déconnexion : le cache ne doit jamais passer d'un compte à l'autre.
  void clearCache() {
    _getCache.clear();
    _getInFlight.clear();
  }

  Future<dynamic> get(String path, {Map<String, String>? query}) {
    final lower = path.toLowerCase();
    if (_liveSegments.any(lower.contains)) return _send('GET', path, query: query);
    final key = '$path?${query?.entries.map((e) => '${e.key}=${e.value}').join('&') ?? ''}';
    final cached = _getCache[key];
    if (cached != null && DateTime.now().difference(cached.at) < _getCacheTtl) {
      return Future.value(cached.data);
    }
    // Deux écrans qui demandent la même chose en même temps partagent une seule requête.
    return _getInFlight[key] ??= _send('GET', path, query: query).then((data) {
      _getCache[key] = (at: DateTime.now(), data: data);
      return data;
    }).whenComplete(() {
      // Bloc (et non `=> remove(key)`) : `remove` renvoie la requête elle-même, et `whenComplete` attendrait alors
      // sa propre fin pour toujours : la requête ne se terminerait jamais.
      _getInFlight.remove(key);
    });
  }

  Future<dynamic> post(String path, {Object? body, Map<String, String>? headers}) =>
      _write('POST', path, body: body, headers: headers);

  Future<dynamic> patch(String path, {Object? body}) => _write('PATCH', path, body: body);

  Future<dynamic> put(String path, {Object? body}) => _write('PUT', path, body: body);

  Future<dynamic> delete(String path, {Object? body}) => _write('DELETE', path, body: body);

  Future<dynamic> _write(String method, String path, {Object? body, Map<String, String>? headers}) async {
    _getCache.clear();
    try {
      return await _send(method, path, body: body, headers: headers);
    } finally {
      _getCache.clear();
    }
  }

  Future<dynamic> _send(
    String method,
    String path, {
    Map<String, String>? query,
    Object? body,
    Map<String, String>? headers,
    bool isRetryAfterRefresh = false,
  }) async {
    final uri = Uri.parse('${ApiConfig.baseUrl}$path').replace(queryParameters: query);
    final token = await _tokenStorage.getAccessToken();

    final request = http.Request(method, uri)
      ..headers['Content-Type'] = 'application/json'
      ..headers.addAll(token != null ? {'Authorization': 'Bearer $token'} : {})
      ..headers.addAll(headers ?? const {});
    if (body != null) request.body = jsonEncode(body);

    final http.Response response;
    try {
      final streamed = await _httpClient.send(request).timeout(_timeout);
      response = await http.Response.fromStream(streamed).timeout(_timeout);
    } on Exception {
      throw ApiException(0, 'Le serveur ne répond pas (délai dépassé ou hors ligne)');
    }

    if (response.statusCode == 401 && !isRetryAfterRefresh && token != null) {
      // Si le serveur est lent ou injoignable, _tryRefresh lève une ApiException(0) : on garde la session au lieu
      // de déconnecter l'utilisateur à tort.
      if (await _tryRefresh()) {
        return _send(method, path, query: query, body: body, headers: headers, isRetryAfterRefresh: true);
      }
      await _tokenStorage.clear();
      _redirectToLogin();
      throw ApiException(401, 'Session expirée, veuillez vous reconnecter');
    }

    if (response.statusCode >= 200 && response.statusCode < 300) {
      if (response.body.isEmpty) return null;
      return jsonDecode(response.body);
    }

    throw ApiException(
      response.statusCode,
      _extractMessage(response.body) ?? 'Erreur serveur (${response.statusCode})',
    );
  }

  String? _extractMessage(String body) {
    try {
      final decoded = jsonDecode(body);
      if (decoded is Map<String, dynamic>) {
        final fieldErrors = decoded['fieldErrors'] as List<dynamic>?;
        if (fieldErrors != null && fieldErrors.isNotEmpty) {
          return fieldErrors.map((e) => (e as Map<String, dynamic>)['message']).join('\n');
        }
        return decoded['message'] as String?;
      }
    } catch (_) {
      // Corps non-JSON (ex. erreur réseau brute) : on retombe sur le message générique.
    }
    return null;
  }

  Future<bool> _tryRefresh() {
    return _refreshInFlight ??= _performRefresh().whenComplete(() => _refreshInFlight = null);
  }

  Future<bool> _performRefresh() async {
    final refreshToken = await _tokenStorage.getRefreshToken();
    if (refreshToken == null) return false;

    try {
      final uri = Uri.parse('${ApiConfig.baseUrl}/api/auth/refresh');
      final response = await _httpClient
          .post(
            uri,
            headers: {'Content-Type': 'application/json'},
            body: jsonEncode({'refreshToken': refreshToken}),
          )
          .timeout(_timeout);
      // Serveur surchargé ou en cours de démarrage : ce n'est pas un refus, la session reste valide.
      if (response.statusCode >= 500 || response.statusCode == 429) {
        throw ApiException(0, 'Le serveur met du temps à répondre, réessayez dans un instant.');
      }
      if (response.statusCode != 200) return false;

      final data = jsonDecode(response.body) as Map<String, dynamic>;
      await _tokenStorage.saveTokens(
        accessToken: data['accessToken'] as String,
        refreshToken: data['refreshToken'] as String,
      );
      return true;
    } on ApiException {
      rethrow;
    } on TimeoutException {
      throw ApiException(0, 'Le serveur met du temps à répondre, réessayez dans un instant.');
    } on http.ClientException {
      throw ApiException(0, 'Connexion impossible, vérifiez votre réseau puis réessayez.');
    } catch (_) {
      // Réponse illisible : on ne peut pas affirmer que la session est invalide.
      throw ApiException(0, 'Réponse inattendue du serveur, réessayez dans un instant.');
    }
  }

  void _redirectToLogin() {
    final navigatorState = navigatorKey.currentState;
    if (navigatorState == null) return;
    navigatorState.pushAndRemoveUntil(
      MaterialPageRoute(builder: (_) => const LoginScreen()),
      (route) => false,
    );
  }
}
