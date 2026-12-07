import 'package:material_ui/material_ui.dart';

import '../models/contest.dart';
import '../services/contest_api.dart';

class ContestListPage extends StatefulWidget {
  const ContestListPage({
    super.key,
    required this.api,
    required this.onOpen,
    this.query = '',
    this.created = false,
  });
  final ContestApi api;
  final ValueChanged<Contest> onOpen;
  final String query;
  final bool created;

  @override
  State<ContestListPage> createState() => _ContestListPageState();
}

class _ContestListPageState extends State<ContestListPage> {
  List<Contest>? _contests;
  String? _error;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    setState(() {
      _error = null;
      _contests = null;
    });
    try {
      final contests = await widget.api.list();
      if (mounted) setState(() => _contests = contests);
    } on ContestApiException catch (error) {
      if (mounted) setState(() => _error = error.message);
    } catch (_) {
      if (mounted) {
        setState(() => _error = 'Unable to connect to the contest service.');
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final query = widget.query.trim().toLowerCase();
    final filtered = _contests
        ?.where((contest) => contest.data.title.toLowerCase().contains(query))
        .toList();
    return Align(
      alignment: Alignment.topCenter,
      child: ConstrainedBox(
        constraints: const BoxConstraints(maxWidth: 1040),
        child: ListView(
          padding: const EdgeInsets.all(24),
          children: [
            Row(
              children: [
                Expanded(
                  child: Text(
                    'Contests',
                    style: Theme.of(context).textTheme.headlineMedium,
                  ),
                ),
                IconButton(
                  onPressed: _load,
                  tooltip: 'Refresh Contests',
                  icon: const Icon(Icons.refresh),
                ),
              ],
            ),
            const SizedBox(height: 8),
            const Text('Explore photography contests.'),
            const SizedBox(height: 24),
            if (widget.created) ...[
              Semantics(
                liveRegion: true,
                child: const Text('Contest created successfully'),
              ),
              const SizedBox(height: 24),
            ],
            if (_contests == null)
              Padding(
                padding: const EdgeInsets.symmetric(vertical: 48),
                child: Center(
                  child: _error == null
                      ? const Column(
                          children: [
                            CircularProgressIndicator(),
                            SizedBox(height: 16),
                            Text('Loading contests…'),
                          ],
                        )
                      : Column(
                          children: [
                            Text(_error!, textAlign: TextAlign.center),
                            const SizedBox(height: 16),
                            TextButton(
                              onPressed: _load,
                              child: const Text('Try Again'),
                            ),
                          ],
                        ),
                ),
              )
            else if (filtered!.isEmpty)
              Card(
                child: Padding(
                  padding: const EdgeInsets.all(32),
                  child: Column(
                    children: [
                      const Icon(Icons.search_off, size: 32),
                      const SizedBox(height: 16),
                      Text(
                        'No contests found',
                        style: Theme.of(context).textTheme.titleLarge,
                      ),
                      const SizedBox(height: 8),
                      Text(
                        query.isEmpty
                            ? 'There are no contests to display yet.'
                            : 'Try a different title or clear your search.',
                        textAlign: TextAlign.center,
                      ),
                    ],
                  ),
                ),
              )
            else
              for (final contest in filtered) ...[
                Card(
                  child: Padding(
                    padding: const EdgeInsets.all(24),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          contest.data.title,
                          style: Theme.of(context).textTheme.titleLarge,
                        ),
                        const SizedBox(height: 12),
                        Text(
                          'Registration Period: ${formatLocalContestDate(contest.data.registrationStartsAt)} – ${formatLocalContestDate(contest.data.registrationEndsAt)}',
                        ),
                        const SizedBox(height: 16),
                        TextButton.icon(
                          onPressed: () => widget.onOpen(contest),
                          icon: const Icon(Icons.arrow_forward, size: 18),
                          label: Text(
                            'View Details',
                            semanticsLabel:
                                'View details for ${contest.data.title}',
                          ),
                        ),
                      ],
                    ),
                  ),
                ),
                const SizedBox(height: 16),
              ],
          ],
        ),
      ),
    );
  }
}
