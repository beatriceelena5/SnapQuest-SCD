import 'package:material_ui/material_ui.dart';

import 'auth/session_controller.dart';
import 'models/contest.dart';
import 'pages/contest_create_page.dart';
import 'pages/contest_detail_page.dart';
import 'pages/contest_list_page.dart';
import 'pages/login_page.dart';
import 'pages/profile_page.dart';
import 'services/contest_api.dart';
import 'theme/app_theme.dart';
import 'widgets/app_header.dart';

enum _Page { home, contests, details, create }

class SnapQuestApp extends StatefulWidget {
  const SnapQuestApp({super.key, required this.controller, this.contests});
  final SessionController controller;
  final ContestApi? contests;

  @override
  State<SnapQuestApp> createState() => _SnapQuestAppState();
}

class _SnapQuestAppState extends State<SnapQuestApp> {
  final _search = TextEditingController();
  _Page _page = _Page.home;
  String? _contestId;
  bool _created = false;
  int _listVersion = 0;

  @override
  void dispose() {
    _search.dispose();
    super.dispose();
  }

  void _navigate(_Page page) => setState(() => _page = page);

  void _searchContests(String query) {
    setState(() {
      _page = _Page.contests;
      _created = false;
    });
  }

  void _onCreated(Contest contest) {
    setState(() {
      _search.clear();
      _created = true;
      _listVersion++;
      _page = _Page.contests;
    });
  }

  @override
  Widget build(BuildContext context) => MaterialApp(
    title: 'SnapQuest',
    debugShowCheckedModeBanner: false,
    theme: AppTheme.light,
    home: ListenableBuilder(
      listenable: widget.controller,
      builder: (context, _) => Scaffold(
        appBar: AppHeader(
          compact: MediaQuery.sizeOf(context).width < 1100,
          search: _search,
          hasContests: widget.contests != null,
          authenticated: widget.controller.isAuthenticated,
          organizer: widget.controller.isOrganizer,
          busy: widget.controller.phase == SessionPhase.loading,
          onHome: () => _navigate(_Page.home),
          onContests: () => _navigate(_Page.contests),
          onCreate: () => _navigate(_Page.create),
          onSearch: _searchContests,
          onLogin: () {
            _navigate(_Page.home);
            widget.controller.login();
          },
          onLogout: () {
            _navigate(_Page.home);
            widget.controller.logout();
          },
        ),
        body: _body(context),
      ),
    ),
  );

  Widget _body(BuildContext context) {
    if (widget.contests != null) {
      switch (_page) {
        case _Page.contests:
          return ContestListPage(
            key: ValueKey(_listVersion),
            api: widget.contests!,
            query: _search.text,
            created: _created,
            onOpen: (contest) => setState(() {
              _contestId = contest.id;
              _page = _Page.details;
            }),
          );
        case _Page.details:
          return ContestDetailPage(
            api: widget.contests!,
            contestId: _contestId!,
            onBack: () => _navigate(_Page.contests),
          );
        case _Page.create:
          return ContestCreatePage(
            api: widget.contests!,
            session: widget.controller,
            onCreated: _onCreated,
            onCancel: () => _navigate(_Page.contests),
          );
        case _Page.home:
          break;
      }
    }
    return Center(
      child: SingleChildScrollView(
        padding: const EdgeInsets.all(24),
        child: ConstrainedBox(
          constraints: const BoxConstraints(maxWidth: 560),
          child: Card(
            child: Padding(
              padding: const EdgeInsets.all(32),
              child: _sessionContent(context),
            ),
          ),
        ),
      ),
    );
  }

  Widget _sessionContent(BuildContext context) =>
      switch (widget.controller.phase) {
        SessionPhase.signedOut => LoginPage(onLogin: widget.controller.login),
        SessionPhase.profile => ProfilePage(
          profile: widget.controller.profile!,
        ),
        SessionPhase.loading => const Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            CircularProgressIndicator(),
            SizedBox(height: 24),
            Text('Loading your session and profile…'),
          ],
        ),
        SessionPhase.error => Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Icon(
              Icons.error_outline,
              size: 40,
              color: Theme.of(context).colorScheme.error,
            ),
            const SizedBox(height: 20),
            Text(widget.controller.errorMessage!, textAlign: TextAlign.center),
            const SizedBox(height: 24),
            FilledButton(
              onPressed: widget.controller.initialize,
              child: const Text('Try Again'),
            ),
          ],
        ),
      };
}
