import 'dart:async';
import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:shared_preferences/shared_preferences.dart';

import '../models/user_model.dart';
import '../services/api_client.dart';
import '../services/app_router.dart';
import '../services/push_notification_service.dart';
import '../services/session_service.dart';
import '../services/token_storage.dart';
import '../services/user_service.dart';
import '../theme/app_colors.dart';
import '../widgets/app_logo.dart';
import 'login_screen.dart';
import 'onboarding_screen.dart';

/// App entry screen: minimalist full-screen brand splash.
/// Deep forest green background with the Maplenou logo centered,
/// no buttons, no loader, no extra copy.
///
/// After a short delay, checks whether a JWT is stored ([TokenStorage]): no
/// token (ou invalide/expiré) envoie un tout premier visiteur vers
/// [OnboardingScreen] (une seule fois, voir [SessionService.hasSeenOnboarding]),
/// puis [LoginScreen] pour les visites suivantes ; une session valide récupère
/// le vrai compte (`GET /api/users/me`) et laisse [AppRouter] décider quelle
/// interface ouvrir selon ses capacités réelles (Acheteur/Vendeur/Livreur —
/// voir `CLAUDE.md` §3).
class SplashScreen extends StatefulWidget {
  const SplashScreen({super.key});

  @override
  State<SplashScreen> createState() => _SplashScreenState();
}

class _SplashScreenState extends State<SplashScreen> {
  static const _cachedUserKey = 'cached_user_json';

  @override
  void initState() {
    super.initState();
    _navigateNext();
  }

  Future<void> _navigateNext() async {
    // Le logo reste au moins 1,2 s, mais on ne fait plus attendre 5 s en plus de la vérification du compte :
    // les deux se déroulent en même temps.
    final results = await Future.wait<Object?>([
      _resolveTarget(),
      Future<void>.delayed(const Duration(milliseconds: 1200)),
    ]);
    final target = results.first as Widget;
    if (!mounted) return;

    Navigator.of(context).pushReplacement(MaterialPageRoute(builder: (_) => target));
    // App lancee en tapant sur un pop-up de notification : on ouvre l'ecran concerne par-dessus
    // l'accueil (apres le remplacement du splash, sinon il serait ecrase).
    WidgetsBinding.instance.addPostFrameCallback((_) => PushNotificationService().handleLaunchNotification());
  }

  Future<Widget> _resolveTarget() async {
    final token = await TokenStorage().getAccessToken();
    if (token == null) {
      final hasSeenOnboarding = await SessionService().hasSeenOnboarding();
      return hasSeenOnboarding ? const LoginScreen() : const OnboardingScreen();
    }

    try {
      // 12 s maximum : au-delà, on ouvre l'application avec le dernier compte connu plutôt que de rester sur le logo.
      final user = await UserService().getCurrentUser().timeout(const Duration(seconds: 12));
      await _rememberUser(user);
      PushNotificationService().initialize();
      return await _homeFor(user);
    } catch (e) {
      // Serveur lent, réveil en cours ou pas de réseau (statusCode 0, délai dépassé) : la session reste valable,
      // on ne déconnecte jamais pour ça. On rouvre l'application avec le dernier compte mémorisé.
      final networkProblem = e is TimeoutException || (e is ApiException && e.statusCode == 0);
      if (networkProblem) {
        final cached = await _cachedUser();
        if (cached != null) return _homeFor(cached);
        return const _OfflineRetry();
      }
      // Token expiré/révoqué et rafraîchissement impossible : repart de zéro.
      await TokenStorage().clear();
      return const LoginScreen();
    }
  }

  /// Ouvre l'interface du compte ; une boutique injoignable ne doit pas bloquer l'ouverture.
  Future<Widget> _homeFor(UserModel user) async {
    try {
      return await AppRouter.resolveHomeScreen(user);
    } catch (_) {
      return AppRouter.resolveHomeScreenOffline(user);
    }
  }

  Future<void> _rememberUser(UserModel user) async {
    try {
      final prefs = await SharedPreferences.getInstance();
      await prefs.setString(_cachedUserKey, jsonEncode(UserService.lastRawUser ?? const <String, dynamic>{}));
    } catch (_) {}
  }

  Future<UserModel?> _cachedUser() async {
    try {
      final prefs = await SharedPreferences.getInstance();
      final raw = prefs.getString(_cachedUserKey);
      if (raw == null) return null;
      return UserModel.fromJson(jsonDecode(raw) as Map<String, dynamic>);
    } catch (_) {
      return null;
    }
  }

  @override
  Widget build(BuildContext context) {
    return AnnotatedRegion<SystemUiOverlayStyle>(
      value: SystemUiOverlayStyle.light.copyWith(
        statusBarColor: Colors.transparent,
        systemNavigationBarColor: AppColors.primary,
      ),
      child: const Scaffold(
        backgroundColor: AppColors.primary,
        body: Center(
          child: AppLogo(variant: AppLogoVariant.stackedWhite, size: 350),
        ),
      ),
    );
  }
}

/// Aucun compte mémorisé et le serveur ne répond pas : écran simple avec un bouton Réessayer (au lieu d'un logo figé).
class _OfflineRetry extends StatelessWidget {
  const _OfflineRetry();

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: AppColors.primary,
      body: Center(
        child: Padding(
          padding: const EdgeInsets.all(32),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              const Text(
                'Le serveur met du temps à répondre.',
                textAlign: TextAlign.center,
                style: TextStyle(color: Colors.white, fontSize: 18),
              ),
              const SizedBox(height: 20),
              FilledButton(
                onPressed: () => Navigator.of(context).pushReplacement(MaterialPageRoute(builder: (_) => const SplashScreen())),
                child: const Text('Réessayer'),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
