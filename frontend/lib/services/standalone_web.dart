import 'package:web/web.dart' as web;

/// Vrai si la page tourne comme application installée (PWA « ajouter à l'écran d'accueil »), pas dans un onglet.
bool isInstalledWebApp() {
  try {
    return web.window.matchMedia('(display-mode: standalone)').matches ||
        web.window.matchMedia('(display-mode: fullscreen)').matches;
  } catch (_) {
    return false;
  }
}
