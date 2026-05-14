# Database Backup and Restore

## Automated daily backup (recommended)

Add to the VM operator's crontab (`crontab -e`):

    0 3 * * * cd /home/youruser/pagamepobre && make db-backup >> /var/log/pagamepobre-backup.log 2>&1

This runs at 3 AM daily, writes a timestamped SQL dump to `backups/`, and prunes
files older than 7 days. Verify it ran: `ls -lh backups/`.

## Manual backup

    make db-backup

## Restore from backup

1. Stop the API so no writes occur during restore:

       docker compose --profile prod stop api-prod

2. Drop and recreate the database:

       docker compose exec -T db psql -U pagamepobre -c "DROP DATABASE pagamepobre;"
       docker compose exec -T db psql -U pagamepobre -c "CREATE DATABASE pagamepobre;"

3. Restore from the dump file:

       docker compose exec -T db psql -U pagamepobre pagamepobre < backups/db-<timestamp>.sql

4. Restart the API:

       docker compose --profile prod start api-prod

## Off-VM backup (strongly recommended)

Keeping backups on the same VM means a VM loss takes the backups too. Copy daily dumps
to a separate location — object storage, another machine, or your laptop:

    # Example: copy latest dump to S3-compatible storage
    aws s3 cp backups/$(ls -t backups | head -1) s3://your-bucket/pagamepobre-backups/

    # Example: rsync to a second server
    rsync -az backups/ user@backup-host:/backups/pagamepobre/
