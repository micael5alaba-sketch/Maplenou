import 'package:flutter/material.dart';

import '../models/seller_dashboard_model.dart';
import '../services/api_client.dart';
import '../services/seller_dashboard_service.dart';
import '../theme/app_color_scheme.dart';
import '../widgets/app_drawer.dart';
import '../widgets/balance_card.dart';
import '../widgets/best_selling_product_widget.dart';
import '../widgets/dashboard_header.dart';
import '../widgets/orders_card.dart';
import '../widgets/revenue_card.dart';
import '../widgets/sales_chart_widget.dart';
import '../widgets/seller_bottom_navigation.dart';
import '../widgets/shop_location_banner.dart';
import 'add_product_screen.dart';
import 'notifications_screen.dart';
import 'orders_management_screen.dart';
import 'seller_profile_screen.dart';
import 'vendor_catalog_screen.dart';
import 'wallet_screen.dart';
import '../widgets/skeleton.dart';

/// Seller's main dashboard, shown after they log in to their seller space:
/// KPIs (revenue, orders, balance), a sales chart, and the best-selling
/// product, plus the seller-specific bottom navigation.
///
/// Backed by [SellerDashboardService] (`GET /api/sellers/me/kpis`).
class SellerDashboardScreen extends StatefulWidget {
  const SellerDashboardScreen({super.key});

  @override
  State<SellerDashboardScreen> createState() => _SellerDashboardScreenState();
}

class _SellerDashboardScreenState extends State<SellerDashboardScreen> {
  final _scaffoldKey = GlobalKey<ScaffoldState>();
  late Future<SellerDashboardModel> _dashboardFuture;

  final SellerTab _currentTab = SellerTab.dashboard;

  @override
  void initState() {
    super.initState();
    _dashboardFuture = SellerDashboardService().getDashboard();
  }

  void _showComingSoon(String feature) {
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(SnackBar(content: Text('$feature bientôt disponible.')));
  }

  // `pushReplacement` dans tous les cas (jamais `pop`/`push`), voir orders_management_screen.dart —
  // sans ça, la pile grandit d'un écran à chaque passage par le dashboard, et les autres onglets
  // (qui supposaient "le dashboard est juste en dessous" avec un `pop()`) atterrissent au mauvais
  // endroit dès qu'on change d'onglet deux fois de suite sans repasser par ici.
  void _onTabSelected(SellerTab tab) {
    if (tab == _currentTab) return;
    switch (tab) {
      case SellerTab.dashboard:
        break;
      case SellerTab.orders:
        Navigator.of(context).pushReplacement(MaterialPageRoute(builder: (_) => const OrdersManagementScreen()));
        break;
      case SellerTab.products:
        Navigator.of(context).pushReplacement(MaterialPageRoute(builder: (_) => const VendorCatalogScreen()));
        break;
      case SellerTab.profile:
        Navigator.of(context).pushReplacement(MaterialPageRoute(builder: (_) => const SellerProfileScreen()));
        break;
    }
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
            DashboardHeader(
              onMenuTap: () => _scaffoldKey.currentState?.openDrawer(),
              onNotificationTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const NotificationsScreen())),
            ),
            Expanded(
              child: FutureBuilder<SellerDashboardModel>(
                future: _dashboardFuture,
                builder: (context, snapshot) {
                  if (snapshot.connectionState == ConnectionState.waiting) {
                    final previous = SellerDashboardService.last;
                    return previous == null ? const LoadingView() : _buildContent(previous);
                  }
                  if (snapshot.hasError || !snapshot.hasData) {
                    return _buildErrorState(snapshot.error);
                  }
                  return _buildContent(snapshot.data!);
                },
              ),
            ),
          ],
        ),
      ),
      floatingActionButton: FloatingActionButton.extended(
        onPressed: () async {
          final added = await Navigator.of(context).push<bool>(MaterialPageRoute(builder: (_) => const AddProductScreen()));
          if (added == true) setState(() => _dashboardFuture = SellerDashboardService().getDashboard());
        },
        icon: const Icon(Icons.add_rounded),
        label: const Text('Ajouter un produit'),
      ),
      bottomNavigationBar: SellerBottomNavigation(
        currentTab: _currentTab,
        onTabSelected: _onTabSelected,
      ),
    );
  }

  Widget _buildErrorState(Object? error) {
    final colors = context.colors;
    return Center(
      child: Padding(
        padding: const EdgeInsets.all(32),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Icon(Icons.error_outline_rounded, size: 48, color: colors.error),
            const SizedBox(height: 12),
            Text(
              error is ApiException ? error.message : 'Impossible de charger le dashboard.',
              textAlign: TextAlign.center,
              style: TextStyle(color: colors.textMuted),
            ),
            const SizedBox(height: 12),
            TextButton(
              onPressed: () => setState(() => _dashboardFuture = SellerDashboardService().getDashboard()),
              child: const Text('Réessayer'),
            ),
          ],
        ),
      ),
    );
  }

  Widget _buildContent(SellerDashboardModel dashboard) {
    return SingleChildScrollView(
      padding: const EdgeInsets.fromLTRB(16, 12, 16, 24),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          _buildGreeting(dashboard),
          const ShopLocationBanner(),
          const SizedBox(height: 24),
          RevenueCard(
            weeklyRevenue: dashboard.weeklyRevenue,
            changePercent: dashboard.revenueChangePercent ?? 0,
          ),
          const SizedBox(height: 16),
          OrdersCard(
            ongoingOrdersCount: dashboard.ongoingOrdersCount,
            readyToShipCount: dashboard.readyToShipCount,
            onTap: () => Navigator.of(context)
                .push(MaterialPageRoute(builder: (_) => const OrdersManagementScreen())),
          ),
          const SizedBox(height: 16),
          BalanceCard(
            availableBalance: dashboard.availableBalance,
            onWithdraw: () =>
                Navigator.of(context).push(MaterialPageRoute(builder: (_) => const WalletScreen())),
          ),
          const SizedBox(height: 24),
          SalesChartWidget(salesByRange: dashboard.salesByRange),
          if (dashboard.bestSellingProduct != null) ...[
            const SizedBox(height: 24),
            BestSellingProductWidget(product: dashboard.bestSellingProduct!),
          ],
        ],
      ),
    );
  }

  Widget _buildGreeting(SellerDashboardModel dashboard) {
    final colors = context.colors;

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(
          'Bonjour, ${dashboard.sellerName}',
          style: TextStyle(fontSize: 22, fontWeight: FontWeight.bold, color: colors.primary),
        ),
        const SizedBox(height: 4),
        Text(
          'Bienvenue dans votre espace vendeur.',
          style: TextStyle(fontSize: 14, color: colors.textMuted),
        ),
      ],
    );
  }
}
