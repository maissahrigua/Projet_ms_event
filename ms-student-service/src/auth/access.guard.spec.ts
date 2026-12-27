import { ExecutionContext, ForbiddenException, UnauthorizedException } from '@nestjs/common';
import { sign } from 'jsonwebtoken';
import { AccessGuard } from './access.guard';

describe('AccessGuard', () => {
  const secret = 'student-guard-test-secret-more-than-32-characters';
  const guard = new AccessGuard();

  beforeAll(() => { process.env.JWT_SECRET = secret; });

  function context(method: string, path: string, role?: 'STUDENT' | 'ADMIN', subject = '13') {
    const authorization = role
      ? `Bearer ${sign({ sub: subject, role }, secret, { algorithm: 'HS256', issuer: 'campuslife', expiresIn: '1h' })}`
      : undefined;
    return {
      switchToHttp: () => ({ getRequest: () => ({ method, path, headers: { authorization } }) }),
    } as unknown as ExecutionContext;
  }

  it('keeps account creation public', () => {
    expect(guard.canActivate(context('POST', '/auth/register'))).toBe(true);
  });

  it('requires a token for protected reads', () => {
    expect(() => guard.canActivate(context('GET', '/students/13'))).toThrow(UnauthorizedException);
  });

  it('allows a student to read only their own record', () => {
    expect(guard.canActivate(context('GET', '/students/13', 'STUDENT', '13'))).toBe(true);
    expect(() => guard.canActivate(context('GET', '/students/14', 'STUDENT', '13'))).toThrow(ForbiddenException);
  });

  it('requires administrator role for writes', () => {
    expect(guard.canActivate(context('POST', '/students', 'ADMIN', 'admin'))).toBe(true);
    expect(() => guard.canActivate(context('POST', '/students', 'STUDENT', '13'))).toThrow(ForbiddenException);
  });
});
