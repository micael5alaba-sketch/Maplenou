import '../models/address_model.dart';
import '../models/user_profile_model.dart';
import 'address_service.dart';
import 'order_service.dart';
import 'user_service.dart';

/// Assemble le profil affiché sur [ProfileScreen] à partir de trois vrais
/// endpoints : `GET /api/users/me` (identité), `GET /api/orders/summary`
/// (badge "commandes en cours") et `GET /api/users/me/addresses` (adresse
/// par défaut). `paymentMethodsSummary` est un texte indicatif seulement :
/// il n'y a pas de "moyen de paiement enregistré" côté acheteur (FedaPay ne
/// mémorise rien), le vrai choix (pays + Mixx by Yas/Moov Money/Carte) se fait à
/// l'étape "Paiement" du panier — le sous-titre le dit explicitement pour
/// éviter de laisser croire qu'on peut le configurer depuis le profil.
class ProfileService {
  final _userService = UserService();
  final _orderService = OrderService();
  final _addressService = AddressService();

  Future<UserProfileModel> getCurrentProfile() async {
    // Les trois appels partent en même temps (avant : l'un après l'autre, le profil mettait trois fois plus de temps).
    final userFuture = _userService.getCurrentUser();
    final ongoingFuture = _orderService.getOngoingCount().then<int>((c) => c).catchError(
          // Le profil doit s'afficher même si ce badge échoue à charger.
          (_) => 0,
        );
    final addressesFuture = _addressService.getAddresses().catchError(
          // Idem : une adresse illisible ne doit pas bloquer tout le profil.
          (Object _) => <AddressModel>[],
        );

    userFuture.ignore(); // erreur rattrapée plus bas par l'await

    ongoingFuture.ignore(); // erreur rattrapée plus bas par l'await

    addressesFuture.ignore(); // erreur rattrapée plus bas par l'await

    final user = await userFuture;
    final int ongoingOrdersCount = await ongoingFuture;
    final List<AddressModel> addresses = await addressesFuture;

    String primaryAddressSummary = 'Aucune adresse enregistrée';
    if (addresses.isNotEmpty) {
      final defaultAddress = addresses.firstWhere((a) => a.isDefault, orElse: () => addresses.first);
      primaryAddressSummary = defaultAddress.summary;
    }

    return UserProfileModel(
      fullName: user.fullName,
      email: user.email ?? user.phoneNumber,
      avatarUrl: user.avatarUrl,
      isVerified: user.phoneVerified,
      ongoingOrdersCount: ongoingOrdersCount,
      primaryAddressSummary: primaryAddressSummary,
      paymentMethodsSummary: 'Choisi à l\'étape paiement (Mixx by Yas, Moov Money, Carte)',
      isApprovedSeller: user.isApprovedSeller,
      hasPendingSellerApplication: user.hasPendingSellerApplication,
    );
  }
}
