# AWS deployment guide

This runbook describes a single-instance synthetic demo. Verification uses local Docker and GitHub Actions. No AWS infrastructure has been provisioned or exercised.

| Component | Intended configuration |
| --- | --- |
| EC2 | Run the tested API image on an instance in the RDS VPC. Keep the container port private and expose only HTTPS through the configured edge. Use an instance role for AWS access. |
| RDS PostgreSQL | Use a private database subnet group and allow port 5432 from the EC2 security group only. Enable backups and validate restoration into an isolated instance. |
| S3 | Store the production storefront build in a private bucket. Keep Block Public Access enabled and let the selected CloudFront distribution read it through Origin Access Control. |
| CloudFront | Use the S3 REST origin for assets. Send `/api/*` to the HTTPS EC2 origin or load balancer and disable API caching. Forward all HTTP methods, Authorization, query strings and the headers required by the API. |
| Redis and Kafka | Supply privately reachable endpoints if enabling those features. The local Compose deployments are for disposable verification. |

## Release procedure

1. Pick a green commit and run the Java 21 and React builds from that revision. Record the commit and the image digest for rollback.
2. Create the EC2 and private PostgreSQL network path. Create a dedicated database and configure the API with the `postgres` profile, `ORDERFLOW_DB_USER`, `ORDERFLOW_DB_PASSWORD` from an approved runtime secret store, and a JDBC URL using the RDS hostname and TLS hostname verification. Mount the trusted RDS CA bundle for the PostgreSQL driver. Use `sslmode=verify-full` and point `sslrootcert` to that bundle. See the [RDS PostgreSQL TLS guide](https://docs.aws.amazon.com/AmazonRDS/latest/UserGuide/PostgreSQL.Concepts.General.SSL.html) and [EC2-to-RDS connectivity guide](https://docs.aws.amazon.com/AmazonRDS/latest/UserGuide/ec2-rds-connect.html).
3. Start the API, allow Flyway to migrate once, and check `/actuator/health` from the allowed network. Keep the `api-docs` profile disabled on the public demo. The in-memory JWT key changes on restart, so plan for users to sign in again after a release. Horizontal API scaling requires a shared issuer and a signing-key lifecycle.
4. Upload `web/dist/` to the private S3 origin. Set `index.html` as the default root object and use short-lived caching for HTML. Preserve hashed assets during rollouts so existing clients can still load them. Configure the CloudFront API behaviour separately and verify that bearer requests reach the API. See [private S3 origins](https://docs.aws.amazon.com/AmazonCloudFront/latest/DeveloperGuide/private-content-restricting-access-to-s3.html) and [CloudFront origin settings](https://docs.aws.amazon.com/AmazonCloudFront/latest/DeveloperGuide/DownloadDistValuesOrigin.html).
5. Against an isolated demo database, run the customer and operator browser smoke journey, including API authorisation, event delivery, rejected payment, checkout retry and refund. Preserve this evidence alongside the release revision. Smoke uses simulated payments and synthetic records.

## Rollback

Restore the previous tested image and HTML version if the database schema is compatible. For a schema failure, stop traffic and restore the backup into an isolated database first. Validate health, migration history, order and outbox consistency, and the smoke journey before redirecting traffic. Keep prior static assets and the previous image available until the release is accepted.
