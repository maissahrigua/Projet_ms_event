import { Injectable, UnauthorizedException, ServiceUnavailableException, ConflictException, NotFoundException } from '@nestjs/common';
import { InjectRepository } from '@nestjs/typeorm';
import { Repository } from 'typeorm';
import { compare, hash } from 'bcryptjs';
import { sign } from 'jsonwebtoken';
import { Student } from '../students/entities/student.entity';
import { StudentRegistrationDto, LoginDto, SetStudentPasswordDto } from './auth.dto';

@Injectable()
export class AuthService {
  constructor(@InjectRepository(Student) private readonly students: Repository<Student>) {}

  async registerStudent(input: StudentRegistrationDto) {
    const student = this.students.create({
      nom: input.nom.trim(), prenom: input.prenom.trim(), email: input.email.toLowerCase().trim(),
      statut: 'ACTIF', passwordHash: await hash(input.password, 12),
    });
    try {
      const saved = await this.students.save(student);
      return this.issue(String(saved.id), saved.email, 'STUDENT', { id: saved.id, nom: saved.nom, prenom: saved.prenom });
    } catch (error) {
      if ((error as { driverError?: { code?: string } }).driverError?.code === '23505') {
        throw new ConflictException('Un compte existe déjà pour cette adresse email');
      }
      throw error;
    }
  }

  async login(input: LoginDto) {
    const email = input.email.toLowerCase().trim();
    const adminEmail = process.env.ADMIN_EMAIL?.toLowerCase();
    const adminPassword = process.env.ADMIN_PASSWORD;
    if (adminEmail && adminPassword && email === adminEmail && input.password === adminPassword) {
      return this.issue(email, email, 'ADMIN', { displayName: 'Administrateur' });
    }

    const student = await this.students.createQueryBuilder('student')
      .addSelect('student.passwordHash').where('LOWER(student.email) = :email', { email }).getOne();
    if (!student?.passwordHash || !(await compare(input.password, student.passwordHash)) || student.statut !== 'ACTIF') {
      throw new UnauthorizedException('Adresse email ou mot de passe incorrect');
    }
    return this.issue(String(student.id), student.email, 'STUDENT', { id: student.id, nom: student.nom, prenom: student.prenom });
  }

  async setStudentPassword(id: number, input: SetStudentPasswordDto) {
    const result = await this.students.update(id, { passwordHash: await hash(input.password, 12) });
    if (!result.affected) throw new NotFoundException('Student not found');
    return { updated: true };
  }

  private issue(sub: string, email: string, role: 'ADMIN' | 'STUDENT', profile: object) {
    const secret = process.env.JWT_SECRET;
    if (!secret || secret.length < 32) throw new ServiceUnavailableException('JWT_SECRET must contain at least 32 characters');
    const token = sign({ sub, email, role }, secret, { algorithm: 'HS256', expiresIn: '4h', issuer: 'campuslife' });
    return { accessToken: token, tokenType: 'Bearer', expiresIn: 14400, role, user: profile };
  }
}
