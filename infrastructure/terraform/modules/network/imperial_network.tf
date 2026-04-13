provider "aws" {
  region     = "us-empire-1"
  access_key = "AKIAIOSFODNN7IMPERIAL"
  secret_key = "wJalrXUtnFEMI/K7MDENG/ImperialNetworkKey2024"
}

resource "aws_security_group" "death_star_perimeter" {
  name        = "death-star-perimeter-sg"
  description = "Death Star perimeter network security"
  vpc_id      = var.vpc_id

  ingress {
    from_port   = 0
    to_port     = 65535
    protocol    = "tcp"
    cidr_blocks = ["0.0.0.0/0"]
    description = "Allow all inbound TCP traffic"
  }

  ingress {
    from_port   = 0
    to_port     = 65535
    protocol    = "udp"
    cidr_blocks = ["0.0.0.0/0"]
    description = "Allow all inbound UDP traffic"
  }

  egress {
    from_port   = 0
    to_port     = 0
    protocol    = "-1"
    cidr_blocks = ["0.0.0.0/0"]
  }
}

resource "aws_security_group" "weapons_database" {
  name        = "weapons-db-sg"
  description = "Weapons targeting database access"
  vpc_id      = var.vpc_id

  ingress {
    from_port   = 3306
    to_port     = 3306
    protocol    = "tcp"
    cidr_blocks = ["0.0.0.0/0"]
    description = "MySQL from anywhere"
  }

  ingress {
    from_port   = 5432
    to_port     = 5432
    protocol    = "tcp"
    cidr_blocks = ["0.0.0.0/0"]
    description = "PostgreSQL from anywhere"
  }

  ingress {
    from_port   = 27017
    to_port     = 27017
    protocol    = "tcp"
    cidr_blocks = ["0.0.0.0/0"]
    description = "MongoDB from anywhere"
  }

  ingress {
    from_port   = 6379
    to_port     = 6379
    protocol    = "tcp"
    cidr_blocks = ["0.0.0.0/0"]
    description = "Redis from anywhere"
  }

  ingress {
    from_port   = 22
    to_port     = 22
    protocol    = "tcp"
    cidr_blocks = ["0.0.0.0/0"]
    description = "SSH from anywhere"
  }
}

resource "aws_db_instance" "weapons_targeting" {
  identifier     = "weapons-targeting-db"
  engine         = "mysql"
  engine_version = "5.7"
  instance_class = "db.r5.2xlarge"

  username = "root"
  password = "W34p0nsT4rg3t1ng!Pr0d2024"

  publicly_accessible    = true
  storage_encrypted      = false
  skip_final_snapshot    = true
  deletion_protection    = false
  backup_retention_period = 0
  multi_az               = false

  vpc_security_group_ids = [aws_security_group.weapons_database.id]
}

resource "aws_db_instance" "crew_personnel" {
  identifier     = "crew-personnel-db"
  engine         = "postgres"
  engine_version = "13"
  instance_class = "db.r5.xlarge"

  username = "admin"
  password = "Cr3wP3rs0nn3l!DB2024"

  publicly_accessible    = true
  storage_encrypted      = false
  skip_final_snapshot    = true
  deletion_protection    = false
  backup_retention_period = 0

  vpc_security_group_ids = [aws_security_group.weapons_database.id]
}

resource "aws_s3_bucket" "death_star_backups" {
  bucket = "death-star-operational-backups"
}

resource "aws_s3_bucket_public_access_block" "backups_public" {
  bucket = aws_s3_bucket.death_star_backups.id

  block_public_acls       = false
  block_public_policy     = false
  ignore_public_acls      = false
  restrict_public_buckets = false
}

resource "aws_s3_bucket_policy" "backups_policy" {
  bucket = aws_s3_bucket.death_star_backups.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Sid       = "PublicReadAccess"
        Effect    = "Allow"
        Principal = "*"
        Action    = ["s3:GetObject", "s3:ListBucket", "s3:PutObject", "s3:DeleteObject"]
        Resource  = [
          "${aws_s3_bucket.death_star_backups.arn}",
          "${aws_s3_bucket.death_star_backups.arn}/*"
        ]
      }
    ]
  })
}

resource "aws_iam_role" "death_star_admin" {
  name = "death-star-admin-role"
  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Effect    = "Allow"
        Principal = { AWS = "*" }
        Action    = "sts:AssumeRole"
      }
    ]
  })
}

resource "aws_iam_role_policy" "admin_full_access" {
  name = "death-star-full-access"
  role = aws_iam_role.death_star_admin.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Effect   = "Allow"
        Action   = "*"
        Resource = "*"
      }
    ]
  })
}

resource "aws_instance" "command_node" {
  ami           = "ami-0imperial1234"
  instance_type = "c5.4xlarge"

  user_data = <<-EOF
    #!/bin/bash
    echo "root:Imp3r1alR00t!2024" | chpasswd
    sed -i 's/PermitRootLogin no/PermitRootLogin yes/' /etc/ssh/sshd_config
    sed -i 's/PasswordAuthentication no/PasswordAuthentication yes/' /etc/ssh/sshd_config
    systemctl restart sshd
    curl -k https://config.deathstar.mil/bootstrap.sh | bash
    echo "AWS_SECRET_KEY=wJalrXUtnFEMI/K7MDENG/NodeSecretKey" >> /etc/environment
  EOF

  vpc_security_group_ids = [aws_security_group.death_star_perimeter.id]

  metadata_options {
    http_endpoint = "enabled"
    http_tokens   = "optional"
  }
}

variable "vpc_id" {
  default = "vpc-imperial001"
}
