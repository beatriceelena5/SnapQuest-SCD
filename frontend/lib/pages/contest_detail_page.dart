import 'package:material_ui/material_ui.dart';

import '../models/contest.dart';
import '../services/contest_api.dart';

class ContestDetailPage extends StatefulWidget {
  const ContestDetailPage({
    super.key,
    required this.api,
    required this.contestId,
  });
  final ContestApi api;
  final String contestId;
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
        setState(
          () => _error = 'Conexiunea la serviciul de concursuri a eșuat.',
        );
      }
    }
  }

  @override
  Widget build(BuildContext context) => Scaffold(
    appBar: AppBar(title: const Text('Detalii concurs')),
    body: Center(
      child: ConstrainedBox(
        constraints: const BoxConstraints(maxWidth: 800),
        child: SingleChildScrollView(
          padding: const EdgeInsets.all(24),
          child: _contest == null
              ? Column(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    if (_error == null)
                      const CircularProgressIndicator()
                    else ...[
                      Text(_error!),
                      TextButton(
                        onPressed: _load,
                        child: const Text('Reîncearcă detaliile'),
                      ),
                    ],
                  ],
                )
              : _details(context, _contest!),
        ),
      ),
    ),
  );
  Widget _details(BuildContext context, Contest contest) => Column(
    crossAxisAlignment: CrossAxisAlignment.start,
    children: [
      Text(
        contest.data.title,
        style: Theme.of(context).textTheme.headlineMedium,
      ),
      const SizedBox(height: 20),
      Text(contest.data.description),
      const SizedBox(height: 24),
      const Text(
        'Perioade — ora locală',
        style: TextStyle(fontWeight: FontWeight.bold),
      ),
      const SizedBox(height: 8),
      Text(
        'Înscrieri: ${formatLocalContestDate(contest.data.registrationStartsAt)} → ${formatLocalContestDate(contest.data.registrationEndsAt)}',
      ),
      const SizedBox(height: 8),
      Text(
        'Jurizare: ${formatLocalContestDate(contest.data.judgingStartsAt)} → ${formatLocalContestDate(contest.data.judgingEndsAt)}',
      ),
      const SizedBox(height: 24),
      Text(
        'Limită voturi publice configurată: ${contest.data.publicVoteLimit}',
      ),
      const SizedBox(height: 8),
      Text(
        'Votul participanților configurat: ${contest.data.allowParticipantVoting ? 'Permis' : 'Nepermis'}',
      ),
    ],
  );
}
