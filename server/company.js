export function createCompanyService({ pool }) {
  if (!pool || typeof pool.query !== 'function' || typeof pool.connect !== 'function') {
    throw new TypeError('A PostgreSQL pool is required.');
  }

  return {
    async getForUser(userId) {
      const result = await pool.query(
        `SELECT c.id, c.name, c.reputation, c.created_at
           FROM company_members m
           JOIN companies c ON c.id = m.company_id
          WHERE m.user_id = $1
          ORDER BY m.joined_at ASC
          LIMIT 1`,
        [userId]
      );
      return result.rows[0] ?? null;
    },

    async createForUser(userId, rawName) {
      const name = typeof rawName === 'string' ? rawName.trim() : '';
      if (name.length < 2 || name.length > 80) {
        const error = new Error('Company name must contain between 2 and 80 characters.');
        error.code = 'COMPANY_NAME_INVALID';
        throw error;
      }

      const client = await pool.connect();
      try {
        await client.query('BEGIN');
        await client.query('SELECT pg_advisory_xact_lock(hashtextextended($1, 0))', [userId]);

        const existing = await client.query(
          'SELECT company_id FROM company_members WHERE user_id = $1 LIMIT 1',
          [userId]
        );
        if (existing.rowCount > 0) {
          const error = new Error('This player already belongs to a company.');
          error.code = 'COMPANY_ALREADY_EXISTS';
          throw error;
        }

        const result = await client.query(
          `INSERT INTO companies (name, owner_user_id)
           VALUES ($1, $2)
           RETURNING id, name, reputation, created_at`,
          [name, userId]
        );
        const company = result.rows[0];
        await client.query(
          `INSERT INTO company_members (company_id, user_id, role)
           VALUES ($1, $2, 'owner')`,
          [company.id, userId]
        );
        await client.query('COMMIT');
        return company;
      } catch (error) {
        await client.query('ROLLBACK');
        throw error;
      } finally {
        client.release();
      }
    }
  };
}
