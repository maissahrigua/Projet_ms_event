import {
  Entity,
  PrimaryGeneratedColumn,
  Column,
} from 'typeorm';

@Entity('students')
export class Student {
  @PrimaryGeneratedColumn()
  id: number;

  @Column()
  nom: string;

  @Column()
  prenom: string;

  @Column({ unique: true })
  email: string;

  @Column({ default: 'ACTIF' })
  statut: string;

  @Column({ type: 'varchar', name: 'password_hash', nullable: true, select: false })
  passwordHash?: string | null;
}
