import {
  IsOptional,
  IsString,
  MaxLength,
} from 'class-validator';

export class CreateStudentProfileDto {
  @IsOptional()
  @IsString()
  @MaxLength(120)
  filiere?: string;

  @IsOptional()
  @IsString()
  @MaxLength(80)
  niveauEtude?: string;

  @IsOptional()
  @IsString()
  @MaxLength(120)
  departement?: string;

  @IsOptional()
  @IsString()
  @MaxLength(20)
  telephone?: string;

  @IsOptional()
  @IsString()
  @MaxLength(500)
  photoUrl?: string;

  @IsOptional()
  @IsString()
  @MaxLength(2000)
  bio?: string;
}
