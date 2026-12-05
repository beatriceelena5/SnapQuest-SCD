import 'package:material_ui/material_ui.dart';

import '../auth/session_controller.dart';
import '../models/contest.dart';
import '../services/contest_api.dart';
import 'contest_create_page.dart';
import 'contest_detail_page.dart';

class ContestListPage extends StatefulWidget {
  const ContestListPage({
    super.key,
    required this.api,
    required this.session,
    this.created = false,
  });
  final ContestApi api;
  final SessionController session;
  final bool created;
  @override
  State<ContestListPage> createState() => _ContestListPageState();
}

class _ContestListPageState extends State<ContestListPage> {
  List<Contest>? _contests;
  String? _error;
  bool _created = false;
  @override
  void initState() {
    super.initState();
    _created = widget.created;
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
        setState(
          () => _error = 'Conexiunea la serviciul de concursuri a eșuat.',
        );
      }
    }
  }

  Future<void> _create() async {
    final created = await Navigator.of(context).push<Contest>(
      MaterialPageRoute(
        builder: (_) =>
            ContestCreatePage(api: widget.api, session: widget.session),
      ),
    );
    if (created != null && mounted) {
      setState(() => _created = true);
      await _load();
    }
  }

  @override
  Widget build(BuildContext context) => ListenableBuilder(
    listenable: widget.session,
    builder: (context, _) => Scaffold(
      appBar: AppBar(
        title: const Text('Concursuri'),
        actions: [
          IconButton(
            onPressed: _load,
            tooltip: 'Reîncarcă lista',
            icon: const Icon(Icons.refresh),
          ),
          if (widget.session.isOrganizer)
            TextButton(
              onPressed: _create,
              child: const Text('Creează concurs'),
            ),
        ],
      ),
      body: _contests == null
          ? Center(
              child: _error == null
                  ? const CircularProgressIndicator()
                  : Column(
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        Text(_error!),
                        TextButton(
                          onPressed: _load,
                          child: const Text('Reîncearcă lista'),
                        ),
                      ],
                    ),
            )
          : ListView(
              padding: const EdgeInsets.all(24),
              children: [
                if (_created)
                  const Padding(
                    padding: EdgeInsets.only(bottom: 16),
                    child: Text('Concurs creat și salvat.'),
                  ),
                if (_contests!.isEmpty)
                  const Text('Nu există concursuri încă.'),
                for (final contest in _contests!)
                  Card(
                    child: Padding(
                      padding: const EdgeInsets.all(16),
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(
                            contest.data.title,
                            style: Theme.of(context).textTheme.titleLarge,
                          ),
                          const SizedBox(height: 8),
                          Text(
                            'Înscrieri: ${formatLocalContestDate(contest.data.registrationStartsAt)} → ${formatLocalContestDate(contest.data.registrationEndsAt)}',
                          ),
                          const SizedBox(height: 8),
                          TextButton(
                            onPressed: () => Navigator.of(context).push(
                              MaterialPageRoute(
                                builder: (_) => ContestDetailPage(
                                  api: widget.api,
                                  contestId: contest.id,
                                ),
                              ),
                            ),
                            child: Text(
                              'Detalii',
                              semanticsLabel:
                                  'Detalii concurs ${contest.data.title}',
                            ),
                          ),
                        ],
                      ),
                    ),
                  ),
              ],
            ),
    ),
  );
}
