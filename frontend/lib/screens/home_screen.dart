import 'package:flutter/material.dart';
import '../services/email_prompt.dart';
import '../widgets/skeleton.dart';
import '../services/app_download_prompt.dart';
import 'package:flutter_staggered_grid_view/flutter_staggered_grid_view.dart';

import '../models/category_model.dart';
import '../models/product_model.dart';
import '../services/api_client.dart';
import '../services/cart_service.dart';
import '../services/category_service.dart';
import '../services/notification_history_service.dart';
import '../services/product_service.dart';
import '../theme/app_color_scheme.dart';
import '../widgets/app_drawer.dart';
import '../widgets/app_logo.dart';
import '../widgets/category_carousel.dart';
import '../widgets/custom_bottom_navigation.dart';
import '../widgets/product_card.dart';
import '../widgets/search_field.dart';
import 'cart_screen.dart';
import 'categories_screen.dart';
import 'favorites_screen.dart';
import 'notifications_screen.dart';
import 'product_details_screen.dart';
import 'profile_screen.dart';

/// Marketplace home screen: header, search bar, promo banner, categories
/// and the popular-products grid, plus the fixed bottom navigation.
///
/// Categories and products are fetched from the Spring Boot backend
/// (`GET /api/categories`, `GET /api/products`) via [CategoryService] and
/// [ProductService].
class HomeScreen extends StatefulWidget {
  const HomeScreen({super.key});

  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends State<HomeScreen> {
  final _scaffoldKey = GlobalKey<ScaffoldState>();
  final _categoryService = CategoryService();
  final _productService = ProductService();

  List<CategoryModel> _categories = [];
  List<ProductModel> _products = [];
  bool _isLoading = true;
  String? _error;
  int _unreadNotifications = 0;

  final HomeTab _currentTab = HomeTab.home;

  @override
  void initState() {
    super.initState();
    _loadData();
    _loadUnreadNotifications();
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted) AppDownloadPrompt.maybeShow(context);
      if (mounted) EmailPrompt.maybeAsk(context);
    });
  }

  Future<void> _loadUnreadNotifications() async {
    // Un visiteur non connecté ou hors ligne n'a pas de compteur : l'erreur ne doit jamais remonter
    // comme exception non rattrapée (le point rouge reste simplement absent).
    try {
      final count = await NotificationHistoryService().unreadCount();
      if (!mounted) return;
      setState(() => _unreadNotifications = count);
    } catch (_) {
      // Pas de notification à afficher.
    }
  }

  Future<void> _openNotifications() async {
    await Navigator.of(context).push(MaterialPageRoute(builder: (_) => const NotificationsScreen()));
    _loadUnreadNotifications();
  }

  Future<void> _loadData() async {
    setState(() {
      _error = null;
      if (_categories.isEmpty && _products.isEmpty) _isLoading = true;
    });
    // 1) Affichage immédiat de ce qu'on avait vu la dernière fois (s'il y a quelque chose).
    if (_categories.isEmpty && _products.isEmpty) {
      final cachedCategories = await _categoryService.getCachedCategories();
      final cachedProducts = await _productService.getCachedPopularProducts();
      if (!mounted) return;
      if (cachedCategories != null && cachedProducts != null) {
        setState(() {
          _categories = cachedCategories;
          _products = cachedProducts;
          _isLoading = false;
        });
      }
    }
    // 2) Données fraîches : les deux requêtes partent en même temps (avant, l'une attendait l'autre).
    try {
      final results = await Future.wait([
        _categoryService.getCategories(),
        _productService.getPopularProducts(),
      ]);
      if (!mounted) return;
      setState(() {
        _categories = results[0] as List<CategoryModel>;
        _products = results[1] as List<ProductModel>;
        _isLoading = false;
      });
    } catch (_) {
      if (!mounted) return;
      // Des données sont déjà affichées : on les garde, sans message d'erreur.
      if (_categories.isNotEmpty || _products.isNotEmpty) return;
      setState(() {
        _error = "Impossible de joindre le serveur. Vérifie que le backend tourne bien.";
        _isLoading = false;
      });
    }
  }

  void _openProductDetails(ProductModel product) {
    Navigator.of(context).push(
      MaterialPageRoute(
        builder: (_) => ProductDetailsScreen(product: product, relatedCatalog: _products),
      ),
    );
  }

  // `pushReplacement` dans tous les cas (jamais `pop`/`popUntil`/`push`) : un `pop()` qui
  // suppose "l'écran précédent est toujours le bon onglet cible" casse dès qu'on change
  // d'onglet deux fois de suite sans repasser par l'accueil (même motif que côté vendeur,
  // voir seller_dashboard_screen.dart).
  void _onTabSelected(HomeTab tab) {
    if (tab == _currentTab) return;
    switch (tab) {
      case HomeTab.home:
        break;
      case HomeTab.categories:
        Navigator.of(context).pushReplacement(MaterialPageRoute(builder: (_) => const CategoriesScreen()));
        break;
      case HomeTab.cart:
        Navigator.of(context).pushReplacement(MaterialPageRoute(builder: (_) => const CartScreen()));
        break;
      case HomeTab.profile:
        Navigator.of(context).pushReplacement(MaterialPageRoute(builder: (_) => const ProfileScreen()));
        break;
    }
  }

  Future<void> _addToCart(ProductModel product) async {
    try {
      await CartService().addProductQuickly(product);
    } on ApiException catch (e) {
      if (!mounted) return;
      ScaffoldMessenger.of(context)
        ..hideCurrentSnackBar()
        ..showSnackBar(SnackBar(content: Text(e.message)));
      return;
    }
    if (!mounted) return;
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(SnackBar(
        content: Text('"${product.name}" ajouté au panier.'),
        action: SnackBarAction(
          label: 'Voir',
          onPressed: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const CartScreen())),
        ),
      ));
  }

  void _searchAndOpenResults(String query) {
    if (query.trim().isEmpty) return;
    Navigator.of(context).push(
      MaterialPageRoute(builder: (_) => CategoriesScreen(initialSearch: query.trim())),
    );
  }

  void _showComingSoon(String feature) {
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(SnackBar(content: Text('$feature bientôt disponible.')));
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      key: _scaffoldKey,
      backgroundColor: context.colors.homeBackground,
      drawer: AppDrawer(onComingSoon: _showComingSoon),
      body: SafeArea(
        child: Column(
          children: [
            _buildHeader(),
            const SizedBox(height: 12),
            Padding(
              padding: const EdgeInsets.symmetric(horizontal: 16),
              child: SearchField(
                hintText: 'Que recherchez-vous ?',
                onSubmitted: _searchAndOpenResults,
              ),
            ),
            Expanded(child: _buildBody()),
          ],
        ),
      ),
      bottomNavigationBar: CustomBottomNavigation(
        currentTab: _currentTab,
        onTabSelected: _onTabSelected,
      ),
    );
  }

  Widget _buildBody() {
    if (_isLoading) {
      return const HomeSkeleton();
    }
    if (_error != null) {
      return Center(
        child: Padding(
          padding: const EdgeInsets.symmetric(horizontal: 32),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              Icon(Icons.cloud_off_rounded, size: 42, color: context.colors.textMuted),
              const SizedBox(height: 12),
              Text(_error!, textAlign: TextAlign.center, style: TextStyle(color: context.colors.textMuted)),
              const SizedBox(height: 16),
              ElevatedButton(onPressed: _loadData, child: const Text('Réessayer')),
            ],
          ),
        ),
      );
    }

    return SingleChildScrollView(
      padding: const EdgeInsets.only(bottom: 24),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const SizedBox(height: 16),
          _buildBanner(),
          const SizedBox(height: 24),
          _buildCategoriesSection(),
          const SizedBox(height: 24),
          _buildProductsSection(),
        ],
      ),
    );
  }

  // ---------------------------------------------------------------------
  // Header: hamburger menu, centered logo + brand name, favorites/notifs.
  // ---------------------------------------------------------------------
  Widget _buildHeader() {
    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 4),
      child: Row(
        children: [
          IconButton(
            icon: Icon(Icons.menu_rounded, color: context.colors.textDark),
            onPressed: () => _scaffoldKey.currentState?.openDrawer(),
          ),
          const Expanded(
            child: Center(
              child: AppLogo(variant: AppLogoVariant.horizontalColor, size: 34),
            ),
          ),
          IconButton(
            icon: Icon(Icons.favorite_border_rounded, color: context.colors.textDark),
            onPressed: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const FavoritesScreen())),
          ),
          _buildNotificationsIcon(),
        ],
      ),
    );
  }

  Widget _buildNotificationsIcon() {
    return Stack(
      clipBehavior: Clip.none,
      children: [
        IconButton(
          icon: Icon(Icons.notifications_none_rounded, color: context.colors.textDark),
          onPressed: _openNotifications,
        ),
        if (_unreadNotifications > 0)
          Positioned(
            top: 8,
            right: 8,
            child: Container(
              width: 9,
              height: 9,
              decoration: BoxDecoration(color: context.colors.error, shape: BoxShape.circle),
            ),
          ),
      ],
    );
  }

  // ---------------------------------------------------------------------
  // Promotional hero banner. Overlaid on a photo, so its text/button stay
  // white/black regardless of the app's light/dark theme.
  // ---------------------------------------------------------------------
  Widget _buildBanner() {
    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: 16),
      child: ClipRRect(
        borderRadius: BorderRadius.circular(24),
        child: SizedBox(
          height: 190,
          width: double.infinity,
          child: Stack(
            fit: StackFit.expand,
            children: [
              Image.asset('assets/images/banner_mode.jpg', fit: BoxFit.cover),
              Container(color: context.colors.accentOrange.withValues(alpha: 0.55)),
              Padding(
                padding: const EdgeInsets.all(20),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  mainAxisAlignment: MainAxisAlignment.center,
                  children: [
                    const Text(
                      "Jusqu'à\n-30% sur la\nmode",
                      style: TextStyle(
                        color: Colors.white,
                        fontSize: 22,
                        fontWeight: FontWeight.bold,
                        height: 1.2,
                      ),
                    ),
                    const SizedBox(height: 14),
                    ElevatedButton(
                      onPressed: () => _showComingSoon('La promotion mode'),
                      style: ElevatedButton.styleFrom(
                        backgroundColor: Colors.black,
                        foregroundColor: Colors.white,
                        elevation: 0,
                        padding: const EdgeInsets.symmetric(horizontal: 20, vertical: 10),
                        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(20)),
                      ),
                      child: const Text('Découvrir', style: TextStyle(fontWeight: FontWeight.w600)),
                    ),
                  ],
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }

  // ---------------------------------------------------------------------
  // Horizontal categories list.
  // ---------------------------------------------------------------------
  Widget _buildCategoriesSection() {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Padding(
          padding: const EdgeInsets.symmetric(horizontal: 16),
          child: Text(
            'Catégories',
            style: TextStyle(fontSize: 18, fontWeight: FontWeight.bold, color: context.colors.textDark),
          ),
        ),
        const SizedBox(height: 14),
        SizedBox(
          height: 100,
          child: CategoryCarousel(
            categories: _categories,
            onCategoryTap: (category) => Navigator.of(context).push(
              MaterialPageRoute(builder: (_) => CategoriesScreen(initialCategory: category)),
            ),
          ),
        ),
      ],
    );
  }

  // ---------------------------------------------------------------------
  // Popular products grid (2 columns).
  // ---------------------------------------------------------------------
  Widget _buildProductsSection() {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Padding(
          padding: const EdgeInsets.symmetric(horizontal: 16),
          child: Row(
            mainAxisAlignment: MainAxisAlignment.spaceBetween,
            children: [
              Expanded(
                child: Text(
                  'Produits populaires',
                  overflow: TextOverflow.ellipsis,
                  style: TextStyle(fontSize: 18, fontWeight: FontWeight.bold, color: context.colors.textDark),
                ),
              ),
              TextButton(
                onPressed: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const CategoriesScreen())),
                style: TextButton.styleFrom(padding: EdgeInsets.zero),
                child: Text(
                  'Voir tout',
                  style: TextStyle(color: context.colors.primary, fontWeight: FontWeight.w600),
                ),
              ),
            ],
          ),
        ),
        const SizedBox(height: 12),
        Padding(
          padding: const EdgeInsets.symmetric(horizontal: 16),
          // Staggered grid (à la AliExpress): each product's own photo
          // ratio drives its card height, so the two columns naturally
          // fall out of alignment instead of sitting in a rigid grid.
          child: MasonryGridView.count(
            shrinkWrap: true,
            physics: const NeverScrollableScrollPhysics(),
            crossAxisCount: 2,
            mainAxisSpacing: 16,
            crossAxisSpacing: 16,
            itemCount: _products.length,
            itemBuilder: (context, index) {
              final product = _products[index];
              return ProductCard(
                product: product,
                onTap: () => _openProductDetails(product),
                onAddToCart: () => _addToCart(product),
              );
            },
          ),
        ),
      ],
    );
  }
}
