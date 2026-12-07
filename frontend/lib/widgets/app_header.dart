import 'package:material_ui/material_ui.dart';

class AppHeader extends StatelessWidget implements PreferredSizeWidget {
  const AppHeader({
    super.key,
    required this.compact,
    required this.search,
    required this.hasContests,
    required this.authenticated,
    required this.organizer,
    required this.busy,
    required this.onHome,
    required this.onContests,
    required this.onCreate,
    required this.onSearch,
    required this.onLogin,
    required this.onLogout,
  });

  final bool compact;
  final TextEditingController search;
  final bool hasContests;
  final bool authenticated;
  final bool organizer;
  final bool busy;
  final VoidCallback onHome;
  final VoidCallback onContests;
  final VoidCallback onCreate;
  final ValueChanged<String> onSearch;
  final VoidCallback onLogin;
  final VoidCallback onLogout;

  @override
  Size get preferredSize => Size.fromHeight(compact ? 144 : 96);

  Widget _searchField() => TextField(
    key: const Key('contest-search'),
    controller: search,
    enabled: hasContests,
    textInputAction: TextInputAction.search,
    onChanged: onSearch,
    onSubmitted: onSearch,
    decoration: InputDecoration(
      hintText: 'Search contests...',
      prefixIcon: const Icon(Icons.search),
      suffixIcon: search.text.isEmpty
          ? null
          : IconButton(
              tooltip: 'Clear Search',
              icon: const Icon(Icons.close),
              onPressed: () {
                search.clear();
                onSearch('');
              },
            ),
    ),
  );

  @override
  Widget build(BuildContext context) {
    final logo = InkWell(
      onTap: onHome,
      borderRadius: BorderRadius.circular(8),
      child: Image.asset(
        'assets/brand/snapquest-horizontal.png',
        width: compact ? 162 : 210,
        height: compact ? 54 : 70,
        fit: BoxFit.contain,
        semanticLabel: 'SnapQuest Home',
      ),
    );
    final authenticationAction = busy
        ? null
        : authenticated
        ? onLogout
        : onLogin;
    final authenticationLabel = authenticated ? 'Logout' : 'Login';
    final authenticationIcon = Icon(
      authenticated ? Icons.logout : Icons.login,
      size: 18,
    );
    final authentication = compact && MediaQuery.sizeOf(context).width < 380
        ? IconButton(
            key: const Key('header-auth'),
            onPressed: authenticationAction,
            tooltip: authenticationLabel,
            icon: authenticationIcon,
          )
        : TextButton.icon(
            key: const Key('header-auth'),
            onPressed: authenticationAction,
            icon: authenticationIcon,
            label: Text(authenticationLabel),
          );
    return AppBar(
      automaticallyImplyLeading: false,
      toolbarHeight: preferredSize.height,
      titleSpacing: compact ? 16 : 24,
      title: compact
          ? Column(
              children: [
                Row(
                  children: [
                    logo,
                    const Spacer(),
                    authentication,
                    PopupMenuButton<String>(
                      tooltip: 'Navigation',
                      onSelected: (value) => switch (value) {
                        'contests' => onContests(),
                        'profile' => onHome(),
                        'create' => onCreate(),
                        _ => null,
                      },
                      itemBuilder: (_) => [
                        if (hasContests)
                          const PopupMenuItem(
                            value: 'contests',
                            child: Text('Contests'),
                          ),
                        if (authenticated)
                          const PopupMenuItem(
                            value: 'profile',
                            child: Text('My Profile'),
                          ),
                        if (hasContests && organizer)
                          const PopupMenuItem(
                            value: 'create',
                            child: Text('Create Contest'),
                          ),
                      ],
                    ),
                  ],
                ),
                const SizedBox(height: 8),
                _searchField(),
              ],
            )
          : Row(
              children: [
                logo,
                const SizedBox(width: 32),
                Expanded(child: _searchField()),
                const SizedBox(width: 24),
                if (hasContests)
                  TextButton(
                    onPressed: onContests,
                    child: const Text('Contests'),
                  ),
                if (authenticated)
                  TextButton(
                    onPressed: onHome,
                    child: const Text('My Profile'),
                  ),
                if (hasContests && organizer) ...[
                  const SizedBox(width: 8),
                  FilledButton(
                    onPressed: onCreate,
                    child: const Text('Create Contest'),
                  ),
                ],
                const SizedBox(width: 8),
                authentication,
              ],
            ),
    );
  }
}
