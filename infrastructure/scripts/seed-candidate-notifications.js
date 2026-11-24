// Run with mongosh against searchjob_notifications after verifying the matching
// applications and status_history rows in searchjob_applications.
// Re-running the script keeps existing read state and does not duplicate rows.
const notificationsDb = db.getSiblingDB('searchjob_notifications');
const crypto = require('crypto');
const recipientId = '2b0b45e1-68a5-4668-8a2e-c63db4312daa';
const recipientEmail = 'thuanbui082004@gmail.com';

const applications = [
  {
    id: '7331ba15-b618-4b4b-8b80-9247b061766d',
    jobId: '07fcc4d9-e965-4fc3-b075-0a0b7988c014',
    title: 'React Frontend Fresher',
    events: [
      ['submitted', '2026-11-06T07:15:17.494296Z', true],
    ],
  },
  {
    id: 'd82180af-3146-40b4-a149-b1ab75e75839',
    jobId: '2935602e-aa99-47e6-9448-44aefd01b626',
    title: 'Senior Software',
    events: [
      ['submitted', '2026-11-06T07:19:28.089190Z', true],
      ['reviewing', '2026-11-06T09:34:01.310115Z', true],
      ['shortlisted', '2026-11-06T09:45:33.194392Z', false],
      ['interview_scheduled', '2026-11-06T09:45:43.719727Z', false],
      ['offered', '2026-11-06T09:45:49.655078Z', false],
      ['hired', '2026-11-06T09:48:48.164275Z', false],
    ],
  },
  {
    id: '94756dc6-9780-407f-9a9b-ccd28962c2ab',
    jobId: 'fa300000-0000-4000-8000-000000000002',
    title: '[QA] Quality Assurance Engineer',
    events: [
      ['submitted', '2026-11-18T00:24:06.972849Z', false],
    ],
  },
];

const statusLabels = {
  reviewing: 'Đang xem xét',
  shortlisted: 'Duyệt hồ sơ (Shortlisted)',
  interview_scheduled: 'Đã lên lịch phỏng vấn',
  offered: 'Gửi thư mời nhận việc (Offer)',
  hired: 'Trúng tuyển',
};

let inserted = 0;
let existing = 0;
for (const application of applications) {
  for (const [status, timestamp, read] of application.events) {
    const submitted = status === 'submitted';
    const createdAt = new Date(timestamp);
    const seedKey = `candidate-application:${application.id}:${status}`;
    const result = notificationsDb.notifications.updateOne(
      { recipient_id: recipientId, 'metadata.seedKey': seedKey },
      { $setOnInsert: {
        _id: crypto.randomUUID(),
        recipient_id: recipientId,
        recipient_email: recipientEmail,
        type: submitted ? 'application_submitted' : 'application_status_changed',
        channel: 'in_app',
        status: 'sent',
        subject: submitted ? 'Nộp hồ sơ thành công' : 'Cập nhật trạng thái hồ sơ',
        body: submitted
          ? `Bạn đã nộp đơn ứng tuyển thành công vào vị trí ${application.title}.`
          : `Hồ sơ ứng tuyển vị trí ${application.title} của bạn đã được cập nhật trạng thái: ${statusLabels[status]}.`,
        action_url: `/applications/${application.id}`,
        metadata: { applicationId: application.id, jobId: application.jobId, seedKey },
        is_read: read,
        read_at: read ? new Date(createdAt.getTime() + 60_000) : null,
        sent_at: createdAt,
        created_at: createdAt,
      } },
      { upsert: true },
    );
    if (result.upsertedCount) inserted++;
    else existing++;
  }
}
printjson({ recipientEmail, inserted, existing,
  total: notificationsDb.notifications.countDocuments({ recipient_id: recipientId }),
  unread: notificationsDb.notifications.countDocuments({ recipient_id: recipientId, is_read: false }) });
