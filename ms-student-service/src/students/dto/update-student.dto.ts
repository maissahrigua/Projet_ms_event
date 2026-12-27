
import {
  IsEmail,
  IsIn,
  IsOptional,
  IsString,
  IsNotEmpty,
} from 'class-validator';

export class UpdateStudentDto {
  @IsOptional()
  @IsString()
  @IsNotEmpty({ message: 'Le nom ne peut pas être vide' })
  nom?: string;

  @IsOptional()
  @IsString()
  @IsNotEmpty({ message: 'Le prénom ne peut pas être vide' })
  prenom?: string;

  @IsOptional()
  @IsEmail({}, { message: 'Adresse email invalide' })
  email?: string;

  @IsOptional()
  @IsIn(['ACTIF', 'INACTIF'], {
    message: 'Le statut doit être ACTIF ou INACTIF',
  })
  statut?: string;
}