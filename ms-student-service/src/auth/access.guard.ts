import {
  CanActivate,
  ExecutionContext,
  ForbiddenException,
  Injectable,
  UnauthorizedException,
} from '@nestjs/common';
import { verify } from 'jsonwebtoken';

type Claims = { sub: string; role: 'STUDENT' | 'ADMIN'; iss: string; exp: number };

@Injectable()
export class AccessGuard implements CanActivate {
  canActivate(context: ExecutionContext): boolean {
    const request = context.switchToHttp().getRequest<{
      method: string;
      path: string;
      headers: Record<string, string | undefined>;
    }>();
    if (
      request.path === '/auth/login' ||
      request.path === '/auth/register' ||
      request.path === '/' ||
      request.path === '/health'
    ) return true;

    const secret = process.env.JWT_SECRET;
    const authorization = request.headers.authorization;
    if (!secret || secret.length < 32 || !authorization?.startsWith('Bearer ')) {
      throw new UnauthorizedException('Authentication required');
    }

    let claims: Claims;
    try {
      claims = verify(authorization.slice(7), secret, {
        algorithms: ['HS256'],
        issuer: 'campuslife',
      }) as Claims;
    } catch {
      throw new UnauthorizedException('Invalid or expired access token');
    }

    if (!['STUDENT', 'ADMIN'].includes(claims.role) || !claims.sub) {
      throw new UnauthorizedException('Invalid access token');
    }
    if (claims.role === 'ADMIN') return true;

    const ownStudentPath = request.path.match(/^\/students\/(\d+)(?:\/profile)?\/?$/);
    const isOwnRead = request.method === 'GET' && ownStudentPath?.[1] === claims.sub;
    if (isOwnRead) return true;
    throw new ForbiddenException('Insufficient role for this operation');
  }
}
