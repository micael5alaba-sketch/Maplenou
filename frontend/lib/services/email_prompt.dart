import 'package:flutter/material.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'api_client.dart';
import 'token_storage.dart';
import 'user_service.dart';

/// Les comptes créés avant l'ajout de l'adresse email à l'inscription n'en ont pas : sans elle, impossible de récupérer
/// son mot de passe. À l'ouverture de l'accueil, un utilisateur connecté sans email est invité à l'ajouter (au plus une
/// fois tous les 3 jours, jamais pour un visiteur).
class EmailPrompt {
  static const _lastAskedKey = 'email_prompt_last_asked';
  static const _repeatAfter = Duration(days: 3);

  static Future<void> maybeAsk(BuildContext context) async {
    try {
      if (await TokenStorage().getAccessToken() == null) return;
      final prefs = await SharedPreferences.getInstance();
      final last = prefs.getInt(_lastAskedKey);
      final now = DateTime.now().millisecondsSinceEpoch;
      if (last != null && now - last < _repeatAfter.inMilliseconds) return;
      final user = await UserService().getCurrentUser();
      if (user.email != null && user.email!.isNotEmpty) return;
      await prefs.setInt(_lastAskedKey, now);
      if (!context.mounted) return;
      await _showDialog(context);
    } catch (_) {
      // Hors ligne ou session expirée : on ne dérange pas.
    }
  }

  static Future<void> _showDialog(BuildContext context) async {
    final controller = TextEditingController();
    String? error;
    await showDialog<void>(
      context: context,
      builder: (dialogContext) => StatefulBuilder(
        builder: (dialogContext, setState) => AlertDialog(
          title: const Text('Ajoutez votre adresse email'),
          content: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              const Text(
                'Elle vous permettra de récupérer votre mot de passe si vous l\'oubliez : un code vous sera envoyé à cette adresse.',
              ),
              const SizedBox(height: 12),
              TextField(
                controller: controller,
                keyboardType: TextInputType.emailAddress,
                decoration: InputDecoration(hintText: 'Adresse email', errorText: error),
              ),
            ],
          ),
          actions: [
            TextButton(onPressed: () => Navigator.of(dialogContext).pop(), child: const Text('Plus tard')),
            TextButton(
              onPressed: () async {
                final email = controller.text.trim();
                if (!RegExp(r'^[^@\s]+@[^@\s]+\.[^@\s]{2,}$').hasMatch(email)) {
                  setState(() => error = 'Saisissez une adresse email valide');
                  return;
                }
                try {
                  await UserService().updateProfile(email: email);
                  if (dialogContext.mounted) Navigator.of(dialogContext).pop();
                } on ApiException catch (e) {
                  setState(() => error = e.message);
                }
              },
              child: const Text('Enregistrer'),
            ),
          ],
        ),
      ),
    );
    controller.dispose();
  }
}
