import 'package:material_ui/material_ui.dart';

import '../auth/session_controller.dart';
import '../models/contest.dart';
import '../services/contest_api.dart';

class ContestCreatePage extends StatefulWidget {
  const ContestCreatePage({
    super.key,
    required this.api,
    required this.session,
  });
  final ContestApi api;
  final SessionController session;
  @override
  State<ContestCreatePage> createState() => _ContestCreatePageState();
}

class _ContestCreatePageState extends State<ContestCreatePage> {
  final _form = GlobalKey<FormState>();
  final _title = TextEditingController();
  final _description = TextEditingController();
  final _limit = TextEditingController();
  final _dates = List.generate(4, (_) => TextEditingController());
  bool? _allowParticipantVoting;
  bool _saving = false;
  String? _error;

  @override
  void dispose() {
    for (final controller in [_title, _description, _limit, ..._dates]) {
      controller.dispose();
    }
    super.dispose();
  }

  Future<void> _submit() async {
    if (_saving || !_form.currentState!.validate()) return;
    if (!widget.session.isOrganizer) {
      setState(() => _error = const ContestApiException(403).message);
      return;
    }
    final draft = ContestDraft(
      title: _title.text,
      description: _description.text,
      registrationStartsAt: parseLocalContestDate(_dates[0].text)!,
      registrationEndsAt: parseLocalContestDate(_dates[1].text)!,
      judgingStartsAt: parseLocalContestDate(_dates[2].text)!,
      judgingEndsAt: parseLocalContestDate(_dates[3].text)!,
      publicVoteLimit: int.parse(_limit.text),
      allowParticipantVoting: _allowParticipantVoting!,
    );
    if (draft.validationError case final error?) {
      setState(() => _error = error);
      return;
    }
    setState(() {
      _saving = true;
      _error = null;
    });
    try {
      final token = await widget.session.authentication.accessToken();
      if (token == null || token.isEmpty) throw const ContestApiException(401);
      final created = await widget.api.create(draft, token);
      if (mounted) Navigator.of(context).pop(created);
    } on ContestApiException catch (error) {
      if (mounted) setState(() => _error = error.message);
    } catch (_) {
      if (mounted) {
        setState(
          () => _error = 'Conexiunea a eșuat. Verifică lista înainte să reîncerci crearea.',
        );
      }
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  @override
  Widget build(BuildContext context) => Scaffold(
    appBar: AppBar(title: const Text('Creează concurs')),
    body: !widget.session.isOrganizer
        ? const Center(child: Text('Este necesar rolul organizer.'))
        : Center(
            child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 720),
              child: SingleChildScrollView(
                padding: const EdgeInsets.all(24),
                child: Form(
                  key: _form,
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.stretch,
                    children: [
                      const Text(
                        'Tema și regulamentul descriptiv pot fi precizate în descriere.',
                      ),
                      const SizedBox(height: 20),
                      TextFormField(
                        controller: _title,
                        decoration: const InputDecoration(labelText: 'Titlu'),
                        maxLength: 200,
                        validator: (value) =>
                            value == null || value.trim().isEmpty
                            ? 'Completează titlul.'
                            : value.length > 200
                            ? 'Maximum 200 de caractere.'
                            : null,
                      ),
                      const SizedBox(height: 16),
                      TextFormField(
                        controller: _description,
                        decoration: const InputDecoration(
                          labelText: 'Descriere',
                        ),
                        maxLength: 5000,
                        minLines: 3,
                        maxLines: 6,
                        validator: (value) =>
                            value == null || value.trim().isEmpty
                            ? 'Completează descrierea.'
                            : value.length > 5000
                            ? 'Maximum 5.000 de caractere.'
                            : null,
                      ),
                      const SizedBox(height: 16),
                      const Text(
                        'Datele sunt în ora locală a browserului: AAAA-LL-ZZ HH:mm. Înscrierile și jurizarea se pot suprapune.',
                      ),
                      const SizedBox(height: 16),
                      for (var index = 0; index < 4; index++)
                        Padding(
                          padding: const EdgeInsets.only(bottom: 16),
                          child: TextFormField(
                            controller: _dates[index],
                            decoration: InputDecoration(
                              labelText: [
                                'Început înscrieri',
                                'Sfârșit înscrieri',
                                'Început jurizare',
                                'Sfârșit jurizare',
                              ][index],
                              hintText: '2026-12-10 10:00',
                            ),
                            validator: (value) =>
                                parseLocalContestDate(value ?? '') == null
                                ? 'Introdu o dată și oră valide: AAAA-LL-ZZ HH:mm.'
                                : null,
                          ),
                        ),
                      TextFormField(
                        controller: _limit,
                        keyboardType: TextInputType.number,
                        decoration: const InputDecoration(
                          labelText: 'Limită voturi publice',
                        ),
                        validator: (value) =>
                            (int.tryParse(value ?? '') ?? 0) < 1
                            ? 'Introdu un număr întreg, cel puțin 1.'
                            : null,
                      ),
                      const SizedBox(height: 16),
                      DropdownButtonFormField<bool>(
                        decoration: const InputDecoration(
                          labelText: 'Votul participanților',
                        ),
                        items: const [
                          DropdownMenuItem(value: true, child: Text('Permis')),
                          DropdownMenuItem(
                            value: false,
                            child: Text('Nepermis'),
                          ),
                        ],
                        onChanged: _saving
                            ? null
                            : (value) => setState(
                                () => _allowParticipantVoting = value,
                              ),
                        validator: (value) =>
                            value == null ? 'Alege explicit o opțiune.' : null,
                      ),
                      const SizedBox(height: 24),
                      if (_error != null)
                        Padding(
                          padding: const EdgeInsets.only(bottom: 16),
                          child: Text(
                            _error!,
                            style: TextStyle(
                              color: Theme.of(context).colorScheme.error,
                            ),
                          ),
                        ),
                      FilledButton(
                        onPressed: _saving ? null : _submit,
                        child: Text(
                          _saving ? 'Se salvează…' : 'Salvează concursul',
                        ),
                      ),
                    ],
                  ),
                ),
              ),
            ),
          ),
  );
}
