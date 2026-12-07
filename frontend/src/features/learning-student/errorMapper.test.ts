import { mapStudentError } from './errorMapper';

describe('mapStudentError', () => {
  it.each([
    [{ status: 403, error: 'EMAIL_NOT_VERIFIED' }, 'Email Verification Required'],
    [{ status: 409, code: 'NOT_ENOUGH_QUESTIONS' }, 'Quiz Not Ready'],
    [{ status: 409, code: 'ATTEMPT_ALREADY_SUBMITTED' }, 'Already Submitted'],
    [{ status: 409, code: 'assessment_already_submitted' }, 'Already Submitted'],
    [{ status: 409, code: 'STUDY_SESSION_ENDED' }, 'Study Session Ended'],
    [{ status: 409, code: 'NO_MISTAKES_TO_PRACTICE' }, 'No Mistakes to Practise'],
    [{ status: 409, code: 'ALREADY_REPORTED' }, 'Already Reported'],
  ])('maps %j to "%s"', (err, title) => {
    expect(mapStudentError(err).title).toBe(title);
  });

  it('keeps the unanswered question ids so the runner can jump to them', () => {
    expect(mapStudentError({ status: 400, code: 'UNANSWERED_QUESTIONS', unansweredQuestionIds: [4, 9] })).toMatchObject({
      code: 'UNANSWERED_QUESTIONS',
      unansweredQuestionIds: [4, 9],
    });
  });

  it('offers a verify-email action for unverified students', () => {
    expect(mapStudentError({ status: 403, code: 'EMAIL_NOT_VERIFIED' }).action).toEqual({
      label: 'Verify Email',
      href: '/dashboard',
    });
  });

  it('never returns an empty message, even for nothing', () => {
    expect(mapStudentError(undefined).message).toMatch(/unexpected/i);
    expect(mapStudentError({ status: 500, message: 'Boom' }).message).toBeTruthy();
  });
});
