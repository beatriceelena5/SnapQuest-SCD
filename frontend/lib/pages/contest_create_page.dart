import 'package:material_ui/material_ui.dart';

import '../auth/session_controller.dart';
import '../models/contest.dart';
import '../services/contest_api.dart';

class ContestCreatePage extends StatefulWidget {
  const ContestCreatePage({
    super.key,
    required this.api,
    required this.session,
    required this.onCreated,
    required this.onCancel,
  });
  final ContestApi api;
  final SessionController session;
  final ValueChanged<Contest> onCreated;
  final VoidCallback onCancel;

  @override
  State<ContestCreatePage> createState() => _ContestCreatePageState();
}

class _ContestCreatePageState extends State<ContestCreatePage> {
  static const _dateLabels = [
    'Registration Start',
    'Registration End',
    'Judging Start',
    'Judging End',
  ];
  final _form = GlobalKey<FormState>();
  final _title = TextEditingController();
  final _description = TextEditingController();
  final _limit = TextEditingController();
  final _dates = List.generate(4, (_) => TextEditingController());
  final _selectedDates = List<DateTime?>.filled(4, null);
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

  Future<void> _pickDateTime(int index) async {
    final initial = _selectedDates[index] ?? DateTime.now();
    final date = await showDatePicker(
      context: context,
      initialDate: initial,
      firstDate: DateTime(1),
      lastDate: DateTime(9999, 12, 31),
      helpText: _dateLabels[index],
      confirmText: 'Next',
      cancelText: 'Cancel',
      initialEntryMode: DatePickerEntryMode.calendarOnly,
    );
    if (date == null || !mounted) return;
    final time = await showTimePicker(
      context: context,
      initialTime: TimeOfDay.fromDateTime(initial),
      helpText: 'Select Time',
      confirmText: 'Set Time',
      cancelText: 'Cancel',
      builder: (context, child) => MediaQuery(
        data: MediaQuery.of(context).copyWith(alwaysUse24HourFormat: true),
        child: child!,
      ),
    );
    if (time == null || !mounted) return;
    final local = localContestDateTime(
      date.year,
      date.month,
      date.day,
      time.hour,
      time.minute,
    );
    if (local == null) {
      setState(
        () => _error = 'This time does not exist in your local time zone. Select another time.',
      );
      return;
    }
    setState(() {
      _selectedDates[index] = local;
      _dates[index].text = formatLocalContestDate(local);
      _error = null;
    });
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
      registrationStartsAt: _selectedDates[0]!,
      registrationEndsAt: _selectedDates[1]!,
      judgingStartsAt: _selectedDates[2]!,
      judgingEndsAt: _selectedDates[3]!,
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
      if (mounted) widget.onCreated(created);
    } on ContestApiException catch (error) {
      if (mounted) setState(() => _error = error.message);
    } catch (_) {
      if (mounted) {
        setState(
          () => _error = 'Connection failed. Check the contest list before trying to create it again.',
        );
      }
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  Widget _dateField(int index) => Padding(
    padding: const EdgeInsets.only(bottom: 16),
    child: TextFormField(
      key: Key('contest-date-$index'),
      controller: _dates[index],
      readOnly: true,
      enabled: !_saving,
      onTap: () => _pickDateTime(index),
      decoration: InputDecoration(
        labelText: _dateLabels[index],
        hintText: 'Select date and time',
        suffixIcon: IconButton(
          tooltip: 'Select ${_dateLabels[index]}',
          onPressed: _saving ? null : () => _pickDateTime(index),
          icon: const Icon(Icons.calendar_today_outlined, size: 20),
        ),
      ),
      validator: (_) =>
          _selectedDates[index] == null ? 'Select a date and time.' : null,
    ),
  );

  @override
  Widget build(BuildContext context) => !widget.session.isOrganizer
      ? const Center(child: Text('The organizer role is required.'))
      : Align(
          alignment: Alignment.topCenter,
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 800),
            child: SingleChildScrollView(
              padding: const EdgeInsets.all(24),
              child: Form(
                key: _form,
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    Text(
                      'Create Contest',
                      style: Theme.of(context).textTheme.headlineMedium,
                    ),
                    const SizedBox(height: 12),
                    const Text(
                      'Describe the photography theme and rules, then set the contest periods.',
                    ),
                    const SizedBox(height: 24),
                    Card(
                      child: Padding(
                        padding: const EdgeInsets.all(24),
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.stretch,
                          children: [
                            Text(
                              'Contest Information',
                              style: Theme.of(context).textTheme.titleLarge,
                            ),
                            const SizedBox(height: 24),
                            TextFormField(
                              controller: _title,
                              enabled: !_saving,
                              decoration: const InputDecoration(
                                labelText: 'Title',
                              ),
                              maxLength: 200,
                              validator: (value) =>
                                  value == null || value.trim().isEmpty
                                  ? 'Enter a title.'
                                  : value.length > 200
                                  ? 'Maximum 200 characters.'
                                  : null,
                            ),
                            const SizedBox(height: 16),
                            TextFormField(
                              controller: _description,
                              enabled: !_saving,
                              decoration: const InputDecoration(
                                labelText: 'Description',
                              ),
                              maxLength: 5000,
                              minLines: 3,
                              maxLines: 6,
                              validator: (value) =>
                                  value == null || value.trim().isEmpty
                                  ? 'Enter a description.'
                                  : value.length > 5000
                                  ? 'Maximum 5,000 characters.'
                                  : null,
                            ),
                          ],
                        ),
                      ),
                    ),
                    const SizedBox(height: 24),
                    Card(
                      child: Padding(
                        padding: const EdgeInsets.all(24),
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.stretch,
                          children: [
                            Text(
                              'Contest Periods',
                              style: Theme.of(context).textTheme.titleLarge,
                            ),
                            const SizedBox(height: 8),
                            const Text(
                              'Select dates and times in your local time zone. Registration and judging may overlap.',
                            ),
                            const SizedBox(height: 24),
                            for (int index = 0; index < 4; index++)
                              _dateField(index),
                          ],
                        ),
                      ),
                    ),
                    const SizedBox(height: 24),
                    Card(
                      child: Padding(
                        padding: const EdgeInsets.all(24),
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.stretch,
                          children: [
                            Text(
                              'Voting Settings',
                              style: Theme.of(context).textTheme.titleLarge,
                            ),
                            const SizedBox(height: 24),
                            TextFormField(
                              controller: _limit,
                              enabled: !_saving,
                              keyboardType: TextInputType.number,
                              decoration: const InputDecoration(
                                labelText: 'Public Vote Limit',
                              ),
                              validator: (value) =>
                                  (int.tryParse(value ?? '') ?? 0) < 1
                                  ? 'Enter a whole number of at least 1.'
                                  : null,
                            ),
                            const SizedBox(height: 24),
                            DropdownButtonFormField<bool>(
                              decoration: const InputDecoration(
                                labelText: 'Allow Participant Voting',
                              ),
                              items: const [
                                DropdownMenuItem(
                                  value: true,
                                  child: Text('Allowed'),
                                ),
                                DropdownMenuItem(
                                  value: false,
                                  child: Text('Not Allowed'),
                                ),
                              ],
                              onChanged: _saving
                                  ? null
                                  : (value) => setState(
                                      () => _allowParticipantVoting = value,
                                    ),
                              validator: (value) =>
                                  value == null ? 'Choose an option.' : null,
                            ),
                          ],
                        ),
                      ),
                    ),
                    const SizedBox(height: 24),
                    if (_error != null) ...[
                      Semantics(
                        liveRegion: true,
                        child: Text(
                          _error!,
                          style: TextStyle(
                            color: Theme.of(context).colorScheme.error,
                          ),
                        ),
                      ),
                      const SizedBox(height: 16),
                    ],
                    FilledButton(
                      onPressed: _saving ? null : _submit,
                      child: Text(_saving ? 'Saving…' : 'Save Contest'),
                    ),
                    const SizedBox(height: 8),
                    TextButton(
                      onPressed: _saving ? null : widget.onCancel,
                      child: const Text('Cancel'),
                    ),
                  ],
                ),
              ),
            ),
          ),
        );
}
