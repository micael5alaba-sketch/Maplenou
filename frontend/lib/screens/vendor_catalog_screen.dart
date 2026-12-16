import 'package:flutter/material.dart';

import '../models/vendor_product_model.dart';
import '../services/api_client.dart';
import '../services/vendor_catalog_service.dart';
import '../theme/app_color_scheme.dart';
import '../widgets/app_drawer.dart';
import '../widgets/filter_chips.dart';
import '../widgets/search_field.dart';
import '../widgets/seller_bottom_navigation.dart';
import '../widgets/vendor_product_card.dart';
import 'add_product_screen.dart';
import 'edit_product_screen.dart';
import 'orders_management_screen.dart';
import 'seller_dashboard_screen.dart';
import 'seller_profile_screen.dart';
import '../widgets/skeleton.dart';

/// Seller's product catalog: search, filter by stock status, and manage
/// each product (edit/view/duplicate/delete) from a 3-dot menu.
///
/// Reuses [SearchField] (buyer catalog's search bar — same rounded,
/// shadowed white input) and [SellerBottomNavigation] rather than
/// building near-duplicates of either.
///
/// Backed by [VendorCatalogService] (`GET/DELETE /api/shops/mine/products`).
class VendorCatalogScreen extends StatefulWidget {
  const VendorCatalogScreen({super.key});

  @override
  State<VendorCatalogScreen> createState() => _VendorCatalogScreenState();
}

class _VendorCatalogScreenState extends State<VendorCatalogScreen> {
  final _scaffoldKey = GlobalKey<ScaffoldState>();
  final _searchController = TextEditingController();
  final _service = VendorCatalogService();

  late Future<List<VendorProductModel>> _productsFuture;
  ProductStockStatus? _selectedStatus;
  String _query = '';

  @override
  void initState() {
    super.initState();
    _productsFuture = _service.getProducts();
    _searchController.addListener(() {
      setState(() => _query = _searchController.text.trim().toLowerCase());
    });
  }

  @override
  void dispose() {
    _searchController.dispose();
    super.dispose();
  }

  void _reload() {
    setState(() => _productsFuture = _service.getProducts());
  }

  List<VendorProductModel> _filter(List<VendorProductModel> products) {
    return products.where((product) {
      final matchesStatus = _selectedStatus == null || product.stockStatus == _selectedStatus;
      final matchesQuery = _query.isEmpty || product.name.toLowerCase().contains(_query);
      return matchesStatus && matchesQuery;
    }).toList();
  }

  void _showComingSoon(String feature) {
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(SnackBar(content: Text('$feature bientôt disponible.')));
  }

  Future<void> _confirmDelete(VendorProductModel product) async {
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (dialogContext) => AlertDialog(
        title: const Text('Supprimer ce produit ?'),
        content: Text('"${product.name}" sera retiré de votre catalogue.'),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(dialogContext).pop(false),
            child: const Text('Annuler'),
          ),
          TextButton(
            onPressed: () => Navigator.of(dialogContext).pop(true),
            child: Text('Supprimer', style: TextStyle(color: context.colors.error)),
          ),
        ],
      ),
    );

    if (confirmed != true || !mounted) return;
    try {
      await _service.deleteProduct(product.id);
      _reload();
      if (!mounted) return;
      ScaffoldMessenger.of(context)
        ..hideCurrentSnackBar()
        ..showSnackBar(SnackBar(content: Text('"${product.name}" supprimé.')));
    } on ApiException catch (e) {
      if (!mounted) return;
      ScaffoldMessenger.of(context)
        ..hideCurrentSnackBar()
        ..showSnackBar(SnackBar(content: Text(e.message)));
    }
  }

  Future<void> _openEdit(VendorProductModel product) async {
    final updated = await Navigator.of(context).push<bool>(
      MaterialPageRoute(builder: (_) => EditProductScreen(productId: product.id)),
    );
    if (updated == true) _reload();
  }

  Future<void> _duplicate(VendorProductModel product) async {
    try {
      await _service.duplicateProduct(product.id);
      _reload();
      if (!mounted) return;
      ScaffoldMessenger.of(context)
        ..hideCurrentSnackBar()
        ..showSnackBar(SnackBar(content: Text('"${product.name}" dupliqué (brouillon à réactiver).')));
    } on ApiException catch (e) {
      if (!mounted) return;
      ScaffoldMessenger.of(context)
        ..hideCurrentSnackBar()
        ..showSnackBar(SnackBar(content: Text(e.message)));
    }
  }

  // `pushReplacement` dans tous les cas (jamais `pop`/`push`), voir orders_management_screen.dart.
  void _onTabSelected(SellerTab tab) {
    if (tab == SellerTab.products) return;
    switch (tab) {
      case SellerTab.dashboard:
        Navigator.of(context).pushReplacement(MaterialPageRoute(builder: (_) => const SellerDashboardScreen()));
        break;
      case SellerTab.orders:
        Navigator.of(context).pushReplacement(MaterialPageRoute(builder: (_) => const OrdersManagementScreen()));
        break;
      case SellerTab.products:
        break;
      case SellerTab.profile:
        Navigator.of(context).pushReplacement(MaterialPageRoute(builder: (_) => const SellerProfileScreen()));
        break;
    }
  }

  @override
  Widget build(BuildContext context) {
    final colors = context.colors;

    return Scaffold(
      key: _scaffoldKey,
      backgroundColor: colors.homeBackground,
      drawer: AppDrawer(onComingSoon: _showComingSoon),
      floatingActionButton: FloatingActionButton(
        backgroundColor: colors.primary,
        foregroundColor: Colors.white,
        onPressed: () async {
          final published = await Navigator.of(context)
              .push<bool>(MaterialPageRoute(builder: (_) => const AddProductScreen()));
          if (published == true) _reload();
        },
        child: const Icon(Icons.add_rounded),
      ),
      body: SafeArea(
        child: Column(
          children: [
            _buildHeader(),
            Expanded(
              child: FutureBuilder<List<VendorProductModel>>(
                future: _productsFuture,
                builder: (context, snapshot) {
                  if (snapshot.connectionState == ConnectionState.waiting) {
                    return const LoadingView();
                  }
                  if (snapshot.hasError) {
                    return _buildErrorState(colors, snapshot.error);
                  }
                  final products = snapshot.data ?? const [];
                  final filtered = _filter(products);
                  return ListView(
                    padding: const EdgeInsets.only(bottom: 90),
                    children: [
                      _buildTitleSection(),
                      Padding(
                        padding: const EdgeInsets.symmetric(horizontal: 16),
                        child: SearchField(hintText: 'Rechercher un produit...', controller: _searchController),
                      ),
                      const SizedBox(height: 14),
                      _buildFilterChips(products),
                      const SizedBox(height: 16),
                      if (filtered.isEmpty)
                        _buildEmptyState()
                      else
                        Padding(
                          padding: const EdgeInsets.symmetric(horizontal: 16),
                          child: Column(
                            children: [
                              for (final product in filtered) ...[
                                VendorProductCard(
                                  product: product,
                                  onEdit: () => _openEdit(product),
                                  onView: () => _openEdit(product),
                                  onDuplicate: () => _duplicate(product),
                                  onDelete: () => _confirmDelete(product),
                                ),
                                const SizedBox(height: 14),
                              ],
                            ],
                          ),
                        ),
                    ],
                  );
                },
              ),
            ),
          ],
        ),
      ),
      bottomNavigationBar: SellerBottomNavigation(
        currentTab: SellerTab.products,
        onTabSelected: _onTabSelected,
      ),
    );
  }

  Widget _buildErrorState(AppColorScheme colors, Object? error) {
    return Center(
      child: Padding(
        padding: const EdgeInsets.all(32),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Icon(Icons.error_outline_rounded, size: 48, color: colors.error),
            const SizedBox(height: 12),
            Text(
              error is ApiException ? error.message : 'Impossible de charger le catalogue.',
              textAlign: TextAlign.center,
              style: TextStyle(color: colors.textMuted),
            ),
            const SizedBox(height: 12),
            TextButton(onPressed: _reload, child: const Text('Réessayer')),
          ],
        ),
      ),
    );
  }

  Widget _buildHeader() {
    final colors = context.colors;

    return Container(
      color: colors.surface,
      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 4),
      child: Row(
        children: [
          IconButton(
            icon: Icon(Icons.menu_rounded, color: colors.textDark),
            onPressed: () => _scaffoldKey.currentState?.openDrawer(),
          ),
          Expanded(
            child: Text(
              'Maplenou Vendor',
              textAlign: TextAlign.center,
              style: TextStyle(fontSize: 17, fontWeight: FontWeight.bold, color: colors.textDark),
            ),
          ),
          Padding(
            padding: const EdgeInsets.only(right: 8),
            child: CircleAvatar(
              radius: 16,
              backgroundColor: colors.primary.withValues(alpha: 0.12),
              child: Text(
                'K',
                style: TextStyle(fontWeight: FontWeight.bold, color: colors.primary),
              ),
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildTitleSection() {
    final colors = context.colors;

    return Padding(
      padding: const EdgeInsets.fromLTRB(16, 16, 16, 16),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            'Catalogue de Produits',
            style: TextStyle(fontSize: 20, fontWeight: FontWeight.bold, color: colors.textDark),
          ),
          const SizedBox(height: 4),
          Text(
            'Gérez votre inventaire et ajoutez de nouvelles créations.',
            style: TextStyle(fontSize: 13, color: colors.textMuted),
          ),
          const SizedBox(height: 16),
        ],
      ),
    );
  }

  Widget _buildFilterChips(List<VendorProductModel> products) {
    int countFor(ProductStockStatus? status) =>
        status == null ? products.length : products.where((p) => p.stockStatus == status).length;

    return FilterChips<ProductStockStatus?>(
      selected: _selectedStatus,
      onSelected: (status) => setState(() => _selectedStatus = status),
      items: [
        FilterChipItem(label: 'Tous', count: countFor(null), value: null),
        FilterChipItem(
          label: ProductStockStatus.inStock.filterLabel,
          count: countFor(ProductStockStatus.inStock),
          value: ProductStockStatus.inStock,
        ),
        FilterChipItem(
          label: ProductStockStatus.outOfStock.filterLabel,
          count: countFor(ProductStockStatus.outOfStock),
          value: ProductStockStatus.outOfStock,
        ),
        FilterChipItem(
          label: ProductStockStatus.lowStock.filterLabel,
          count: countFor(ProductStockStatus.lowStock),
          value: ProductStockStatus.lowStock,
        ),
      ],
    );
  }

  Widget _buildEmptyState() {
    final colors = context.colors;

    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 48),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        children: [
          Icon(Icons.inventory_2_outlined, size: 48, color: colors.textMuted),
          const SizedBox(height: 12),
          Text('Aucun produit ne correspond.', style: TextStyle(color: colors.textMuted, fontWeight: FontWeight.w500)),
        ],
      ),
    );
  }
}
