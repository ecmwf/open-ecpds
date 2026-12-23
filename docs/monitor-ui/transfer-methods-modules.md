# Transfer Methods & Modules

OpenECPDS connects to remote systems through two layers.

- A **transfer module** (also called an ECtrans module) is a software component that implements one
  protocol or storage back end, such as FTP, SFTP, WebDAV, S3, Azure or Google Cloud Storage. The list of
  modules and their options is in [Transfer modules](../transfer-modules/index.md).
- A **transfer method** is a named configuration that points to one module. When you create a
  host, you choose its **Transfer Protocol**: this is a transfer method. Several hosts can share one method.

For example, a method called `Sftp` can use the module `sftp`. Hosts that deliver files over SFTP then
all select the method `Sftp`. See also [Entities](../concepts/entities.md#transfer-methods) and the
[Glossary](../glossary.md).

Both lists are under **Transmission** in the menu: **Transfer Methods** (URL path
`/do/transfer/method`) and **Transfer Modules** (URL path `/do/transfer/module`).

## Who can use the pages

Access is decided by the **Web Categories** assigned to your Web User; each category grants URL
paths (see [Users & Access Control](users.md)). A category must grant `/do/transfer/method`
to open the methods pages, and `/do/transfer/module` to open the modules pages. The **Create**,
**Edit** and **Delete** forms are under the same paths. In the standalone installation, these paths
belong to the category `transfer admin`.

## Transfer Methods

![Transfer Methods](img/transfer-methods.png)

The list shows one row for each method.

| Column | Meaning |
|---|---|
| **Name** | The name of the method. Click it to open the detail page. |
| **Comment** | A free-text description. |
| **Restrict** | Yes or No. A flag stored with the method. It does not change how files are delivered; a method with **Restrict** set is not eligible for Host password rotation (see [Rotation Grants](users.md#rotation-grants)). |
| **Resolve** | Yes or No. When it is No, a path that contains `..` is refused. |
| **Enabled** | Yes or No. Whether the method can be used. |
| **Actions** | **Module Guide** (opens the reference of the options of the linked module; greyed out when there is no guide), **Edit** and **Delete**. |

The **Cols** menu (**Auto**, **All**, **Compact**, **Custom**) selects the columns. **Compact** hides **Comment**,
**Restrict** and **Resolve**. **Name** is always shown. Click **Create** to add a method.

The detail page shows the **Name**, **Value**, **Transfer Module** (a link to the module), **Comment**, **Restrict**,
**Resolve** and **Enabled**, with buttons to create, edit or delete a method.

### Create or edit a method

| Field | Meaning |
|---|---|
| **Name** | Letters and digits only, for example `Ftp`. The name cannot be changed later. The form tells you when a name is already taken. |
| **Value** | A free-text value stored with the method. Directory scripts of hosts can read it with the variable `$transferMethod[value]` (see [Acquisition Directory](../host-directory/acquisition.md)). |
| **Transfer Module** | The module that implements the method. The list contains the modules defined on the **Transfer Modules** page. |
| **Comment** | A free-text description. |
| **Restrict** | A flag stored with the method (see the list above). Leave it off unless you want to exclude the method from Host password rotation. |
| **Resolve** | When switched off, a delivery whose path contains `..` as a path element is refused. |
| **Enabled** | When switched off, the method is not active. |

Click **Process** to save. For a deletion, the form asks for a confirmation and the button is **Permanently Delete**.

## Transfer Modules

![Transfer Modules](img/transfer-modules.png)

The list shows one row for each module defined in OpenECPDS.

| Column | Meaning |
|---|---|
| **Name** | The name of the module, for example `sftp`. Click it to open the detail page. |
| **Class Name** | The Java class that implements the module. |
| **Class Path** | The directory from which the class is loaded, for example `${mover.dir}/lib/ectrans`. **default** (in italic) is shown when no path is set. |
| **Enabled** | Yes or No. |
| **Actions** | **Module Guide**, **Edit** and **Delete**. |

The **Cols** menu works as for methods; **Compact** hides **Class Name** and **Class Path**. Click **Create** to add a module.
The form has the fields **Name**, **Class Name**, **Class Path** and **Enabled**.

!!! note
    The standard modules are installed with OpenECPDS. Change them only when you know what you do:
    a method that points to a module that is missing or disabled cannot be used by its hosts.

### Task: see which options a protocol supports

1. Open **Transmission → Transfer Methods** (or **Transfer Modules**).
2. Click **Module Guide** in the row of the method or module.
3. Read the options in the side panel. The same guide opens from the **Options** section of a host.
4. Copy the options that you need into the **Properties** of the host (see [Transfer Hosts](hosts.md)).

### Task: add a second SFTP configuration

1. Open **Transmission → Transfer Methods** and click **Create**.
2. Enter a **Name** such as `SftpKey`, select the **Transfer Module** `sftp`, and add a **Comment**.
3. Click **Process**.
4. Edit a host and select `SftpKey` as its **Transfer Protocol**.
