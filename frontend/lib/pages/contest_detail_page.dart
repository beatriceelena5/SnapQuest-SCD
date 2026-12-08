import 'package:material_ui/material_ui.dart';

import '../models/contest.dart';
import '../services/contest_api.dart';

class ContestDetailPage extends StatefulWidget {
  const ContestDetailPage({
    super.key,
    required this.api,
    required this.contestId,
    required this.onBack,
  });
  final ContestApi api;
  final String contestId;
  final VoidCallback onBack;

  @override
  State<ContestDetailPage> createState() => _ContestDetailPageState();
}

class _ContestDetailPageState extends State<ContestDetailPage> {
  Contest? _contest;
  String? _error;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    setState(() {
      _error = null;
      _contest = null;
    });
    try {
      final contest = await widget.api.get(widget.contestId);
      if (mounted) setState(() => _contest = contest);
    } on ContestApiException catch (error) {
      if (mounted) setState(() => _error = error.message);
    } catch (_) {
      if (mounted) {
        setState(() => _error = 'Unable to connect to the contest service.');
      }
    }
  }

  @override
  Widget build(BuildContext context) => Align(
    alignment: Alignment.topCenter,
    child: ConstrainedBox(
      constraints: const BoxConstraints(maxWidth: 880),
      child: SingleChildScrollView(
        padding: const EdgeInsets.all(24),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Align(
              alignment: Alignment.centerLeft,
              child: TextButton.icon(
                onPressed: widget.onBack,
                icon: const Icon(Icons.arrow_back, size: 18),
                label: const Text('Back to Contests'),
              ),
            ),
            const SizedBox(height: 16),
            Text(
              'Contest Details',
              style: Theme.of(context).textTheme.titleMedium,
            ),
            const SizedBox(height: 16),
            if (_contest == null)
              Padding(
                padding: const EdgeInsets.all(32),
                child: _error == null
                    ? const Center(child: CircularProgressIndicator())
                    : Column(
                        children: [
                          Text(_error!, textAlign: TextAlign.center),
                          TextButton(
                            onPressed: _load,
                            child: const Text('Try Again'),
                          ),
                        ],
                      ),
              )
            else
              _details(context, _contest!),
          ],
        ),
      ),
    ),
  );

  Widget _details(BuildContext context, Contest contest) => Card(
    child: Padding(
      padding: const EdgeInsets.all(24),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            contest.data.title,
            style: Theme.of(context).textTheme.headlineMedium,
          ),
          const SizedBox(height: 20),
          Semantics(
            container: true,
            label: contest.data.description,
            excludeSemantics: true,
            child: SelectableText(contest.data.description),
          ),
          const Divider(),
          Text(
            'Registration Period',
            style: Theme.of(context).textTheme.titleMedium,
          ),
          const SizedBox(height: 8),
          Text(
            '${formatLocalContestDate(contest.data.registrationStartsAt)} – ${formatLocalContestDate(contest.data.registrationEndsAt)}',
          ),
          const SizedBox(height: 24),
          Text(
            'Judging Period',
            style: Theme.of(context).textTheme.titleMedium,
          ),
          const SizedBox(height: 8),
          Text(
            '${formatLocalContestDate(contest.data.judgingStartsAt)} – ${formatLocalContestDate(contest.data.judgingEndsAt)}',
          ),
          const SizedBox(height: 12),
          const Text('All times are shown in your local time zone.'),
          const Divider(),
          Text(
            'Public Vote Limit',
            style: Theme.of(context).textTheme.titleMedium,
          ),
          const SizedBox(height: 8),
          Text('${contest.data.publicVoteLimit}'),
          const SizedBox(height: 24),
          Text(
            'Allow Participant Voting',
            style: Theme.of(context).textTheme.titleMedium,
          ),
          const SizedBox(height: 8),
          Text(contest.data.allowParticipantVoting ? 'Allowed' : 'Not Allowed'),
        ],
      ),
    ),
  );
}
