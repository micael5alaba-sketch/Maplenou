import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:url_launcher/url_launcher.dart';

import '../config/api_config.dart';
import '../theme/app_color_scheme.dart';
import 'standalone_stub.dart' if (dart.library.js_interop) 'standalone_web.dart';

/// Invite les utilisateurs de la version web (connectés ou non) à installer l'application Android.
/// La fenêtre ne s'affiche que sur un navigateur Android, au plus une fois tous les 7 jours ; l'entrée
/// « Télécharger l'application » du profil reste disponible en permanence.
class AppDownloadPrompt {
  static const _lastShownKey = 'app_download_prompt_last_shown';
  static const _repeatAfter = Duration(days: 7);

  /// Vrai sur le web dans un navigateur, sauf iPhone/iPad (l'application proposée est un fichier Android) et sauf
  /// quand le site est déjà installé comme application : on ne propose plus de télécharger ce qu'on a déjà.
  static bool get isAvailable =>
      kIsWeb && defaultTargetPlatform != TargetPlatform.iOS && !isInstalledWebApp();

  static Future<void> openDownloadPage() async {
    await launchUrl(Uri.parse(ApiConfig.appDownloadUrl), mode: LaunchMode.externalApplication);
  }

  /// Affiche la fenêtre si on est sur un navigateur Android et qu'elle n'a pas été montrée récemment.
  static Future<void> maybeShow(BuildContext context) async {
    if (!isAvailable || defaultTargetPlatform != TargetPlatform.android) return;
    try {
      final prefs = await SharedPreferences.getInstance();
      final last = prefs.getInt(_lastShownKey);
      final now = DateTime.now().millisecondsSinceEpoch;
      if (last != null && now - last < _repeatAfter.inMilliseconds) return;
      await prefs.setInt(_lastShownKey, now);
    } catch (_) {
      return;
    }
    if (!context.mounted) return;
    final colors = context.colors;
    await showModalBottomSheet<void>(
      context: context,
      backgroundColor: colors.surface,
      shape: const RoundedRectangleBorder(borderRadius: BorderRadius.vertical(top: Radius.circular(20))),
      builder: (sheetContext) => SafeArea(
        child: Padding(
          padding: const EdgeInsets.fromLTRB(20, 20, 20, 16),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text('Installez l\'application Maplenou',
                  style: TextStyle(fontSize: 18, fontWeight: FontWeight.bold, color: colors.textDark)),
              const SizedBox(height: 8),
              Text(
                'Plus rapide, avec les notifications de vos commandes et livraisons. '
                'Téléchargez l\'application Android en quelques secondes.',
                style: TextStyle(color: colors.textMuted),
              ),
              const SizedBox(height: 16),
              SizedBox(
                width: double.infinity,
                child: FilledButton.icon(
                  icon: const Icon(Icons.download_rounded),
                  label: const Text('Télécharger l\'application'),
                  onPressed: () {
                    Navigator.of(sheetContext).pop();
                    openDownloadPage();
                  },
                ),
              ),
              Align(
                alignment: Alignment.center,
                child: TextButton(
                  onPressed: () => Navigator.of(sheetContext).pop(),
                  child: const Text('Plus tard'),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
